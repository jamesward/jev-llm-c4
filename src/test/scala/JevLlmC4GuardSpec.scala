import ConnectFour.*
import com.jamesward.zio_http_guard.guard.{Guard, NewKeyPerClient}
import zio.*
import zio.http.*
import zio.json.*
import zio.test.*

object JevLlmC4GuardSpec extends ZIOSpecDefault:
  private val ModelId = BedrockModelCatalog.Glm47Flash.id
  private val cached = StartGameRequest(ModelId, "llm")

  // stand-ins for the routes, so the guard's own decisions are what's tested
  private def guardedStub(guard: Guard) = Routes(
    Method.GET / "api" / "health" -> handler(Response.text("ok")),
    Method.POST / "api" / "games" -> handler(Response.text("started")),
    Method.GET / "api" / "games" / string("id") -> handler((_: String, _: Request) => Response.text("game")),
  ).sandbox @@ guard.middleware

  // the guard identifies a client by X-Forwarded-For (Heroku's router appends it)
  private def from(ip: String, request: Request): Request = request.addHeader("X-Forwarded-For", ip)

  private def start(ip: String, game: StartGameRequest): Request =
    from(ip, Request.post(URL(Path.root / "api" / "games"), Body.fromString(game.toJson)))

  private def get(ip: String, path: Path): Request = from(ip, Request.get(URL(path)))

  private def replaysOnly(game: StartGameRequest): UIO[Boolean] = ZIO.succeed(game == cached)

  def spec = suite("JevLlmC4Guard")(
    test("a client gets 429 past its computed-game budget, while its replays, its other requests and other clients pass"):
      for
        guard    <- JevLlmC4Guard.make(replaysOnly, NewKeyPerClient.Settings(perClient = 2, window = 10.minutes))
        routes    = guardedStub(guard)
        computed <- ZIO.foreach(1 to 3)(_ => routes.runZIO(start("10.0.0.1", StartGameRequest(ModelId, "jev"))))
        replay   <- routes.runZIO(start("10.0.0.1", cached))
        game     <- routes.runZIO(get("10.0.0.1", Path.root / "api" / "games" / "x"))
        other    <- routes.runZIO(start("10.0.0.2", StartGameRequest(ModelId, "jev")))
      yield assertTrue(
        computed.map(_.status) == Seq(Status.Ok, Status.Ok, Status.TooManyRequests),
        replay.status == Status.Ok,
        game.status == Status.Ok,
        other.status == Status.Ok,
      )
    ,
    test("a start whose body can't be read as a game counts against the budget"):
      for
        guard  <- JevLlmC4Guard.make(replaysOnly, NewKeyPerClient.Settings(perClient = 1, window = 10.minutes))
        routes  = guardedStub(guard)
        first  <- routes.runZIO(from("10.0.0.5", Request.post(URL(Path.root / "api" / "games"), Body.fromString("not json"))))
        second <- routes.runZIO(start("10.0.0.5", StartGameRequest(ModelId, "jev")))
      yield assertTrue(first.status == Status.Ok, second.status == Status.TooManyRequests)
    ,
    test("a probe path is a 404 and flags the client, whose health checks still pass"):
      for
        guard      <- JevLlmC4Guard.make(replaysOnly)
        routes      = guardedStub(guard)
        probe      <- routes.runZIO(get("10.0.0.3", Path.root / ".env"))
        afterProbe <- routes.runZIO(get("10.0.0.3", Path.root / "api" / "games" / "x")).flatMap(_.body.asString)
        health     <- routes.runZIO(get("10.0.0.3", Path.root / "api" / "health")).flatMap(_.body.asString)
        bystander  <- routes.runZIO(get("10.0.0.4", Path.root / "api" / "games" / "x")).flatMap(_.body.asString)
      yield assertTrue(
        probe.status == Status.NotFound,
        afterProbe != "game",
        health == "ok",
        bystander == "game",
      )
    ,
    test("GameService reports a start as a replay only once its game is cached"):
      val chooser = new MoveChooser:
        def choose(player: Player, board: Board, modelId: String): Task[MoveChooser.Selection] =
          ZIO.succeed(MoveChooser.Selection(if player == Player.Jev then 0 else 1, "scripted"))
      val request = StartGameRequest(ModelId, "jev")
      (for
        service <- ZIO.service[GameService]
        before  <- service.replays(request)
        started <- service.start(request)
        _       <- service.events(started.id).someOrFail("missing event stream").flatMap(_.runDrain)
        after   <- service.replays(request)
        other   <- service.replays(StartGameRequest(ModelId, "llm"))
        unknown <- service.replays(StartGameRequest("no-such-model", "jev"))
      yield assertTrue(!before, after, !other, !unknown))
        .provideLayer((ZLayer.succeed(chooser) ++ ModelAvailability.allCatalog) >>> GameService.layer(Duration.Zero))
    @@ TestAspect.timeout(5.seconds),
    test("the app's start handler still reads the body the guard read"):
      val chooser = new MoveChooser:
        def choose(player: Player, board: Board, modelId: String): Task[MoveChooser.Selection] = ZIO.never
      (for
        response <- JevLlmC4Guard(Main.routes).runZIO(start("10.0.0.6", StartGameRequest(ModelId, "jev")))
        body     <- response.body.asString
      yield assertTrue(response.status == Status.Created, body.fromJson[GameSnapshot].exists(_.modelId == ModelId)))
        .provideSome[Scope](
          ZLayer.succeed(chooser),
          ModelAvailability.allCatalog,
          GameService.layer(Duration.Zero),
          JevLlmC4Guard.layer,
        )
    @@ TestAspect.timeout(5.seconds),
  )
