import ConnectFour.StartGameRequest
import com.jamesward.zio_http_guard.guard.*
import zio.*
import zio.http.*
import zio.json.*

/**
 * jev-llm-c4's configuration of zio-http-guard, applied outermost to every route.
 *
 * - `new-key` limits each client to `GUARD_GAME_NEW_KEYS_PER_CLIENT` (default 5) computed games per
 *   `GUARD_GAME_NEW_KEYS_WINDOW` (default 10m) and answers the rest with `429`, without blocking its
 *   other requests. A `POST /api/games` that isn't a cached replay plays a whole game of paid calls
 *   (Bedrock and Jev, one per move); a cached replay calls no model and isn't counted. `GameService`
 *   also bounds computed games across all clients (concurrent, and per minute).
 * - `probe-shape` answers scanner paths (`.env`, `.php`, `wp-admin`, …; `Probe.suspectPath`) with a
 *   `404` and flags the client for `GUARD_FLAG_FOR`.
 * - `client-hints` blocks requests whose Chrome client hints contradict their User-Agent.
 *
 * `GET /api/health` always passes, even for a flagged client.
 * Thresholds, actions and the mode are `GUARD_*` config vars (zio-http-guard's README).
 */
object JevLlmC4Guard:

  private given CanEqual[Method, Method] = CanEqual.derived

  val gameSettings: NewKeyPerClient.Settings = NewKeyPerClient.Settings(perClient = 5, window = 10.minutes)

  private def isStart(request: Request): Boolean =
    request.method == Method.POST && request.path.segments.toList == List("api", "games")

  private def isHealth(request: Request): Boolean =
    request.path.segments.toList == List("api", "health")

  // MCP clients' OAuth discovery tries `.well-known` under an endpoint too, which `Probe.suspectPath`
  // allows only as the first segment: judge the path without its `.well-known` segments.
  private def isProbe(path: Path): Boolean =
    Probe.suspectPath(path.segments.filterNot(_ == ".well-known").foldLeft(Path.root)(_ / _))

  /**
   * The game a start request asks for, if its body can be read here. The server aggregates request
   * bodies, so reading it doesn't consume it for the handler.
   */
  private def startRequest(request: Request): UIO[Option[StartGameRequest]] =
    if request.body.isComplete && request.body.knownContentLength.exists(_ <= Main.MaxStartGameRequestBytes) then
      request.body.asString.foldCauseZIO(
        cause => ZIO.logWarningCause("guard: could not read a game request; counting it", cause).as(None),
        body => ZIO.succeed(body.fromJson[StartGameRequest].toOption),
      )
    else ZIO.none

  // Only a replay is free: a start whose body can't be read or decoded counts (its handler refuses it).
  private def computesGame(replays: StartGameRequest => UIO[Boolean])(request: Request): UIO[Boolean] =
    startRequest(request).flatMap:
      case Some(start) => replays(start).map(!_)
      case None        => ZIO.succeed(true)

  def make(
    replays: StartGameRequest => UIO[Boolean],
    games: NewKeyPerClient.Settings = gameSettings,
  ): ZIO[Scope, Config.Error, Guard] =
    for
      config   <- ZIO.config(GuardConfig.config())
      settings <- ZIO.config(NewKeyPerClient.settings("GUARD_GAME", games))
      // every computed game counts: the budget is of requests, not of distinct models
      perGame  <- NewKeyPerClient.make(settings, request => Option.when(isStart(request))(request), computesGame(replays))
      guard    <- Guard.make(
                    config,
                    Chunk(Probe.path(isProbe), perGame, ClientHints.detector),
                    actionFor = (_, request) => Option.when(isHealth(request))(Action.Pass),
                  )
    yield guard

  val layer: ZLayer[GameService, Config.Error, Guard] =
    ZLayer.scoped(ZIO.serviceWithZIO[GameService](service => make(service.replays)))

  /**
   * `routes` behind the guard. The defect log, the request log and the `request_id` annotation are inside
   * it, so their lines carry the guard's annotations.
   */
  def apply[Env, Err](routes: Routes[Env, Err]): Routes[Env & Guard, Err] =
    routes @@ AppLogging.logDefects @@ Middleware.requestLogging(loggedRequestHeaders = ClientId.identifyingHeaders) @@
      AppLogging.requestId @@ Guard.fromEnvironment
