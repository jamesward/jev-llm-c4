import ConnectFour.*
import com.jamesward.zio_http_guard.guard.Guard
import zio.*
import zio.http.*
import zio.test.*

/** What's logged when something fails: heroku-ops alerts on one FATAL line or a run of ERROR ones. */
object FailureLoggingSpec extends ZIOSpecDefault:
  private val model = BedrockModelCatalog.Glm47Flash

  /** A client whose every request gets `respond`'s answer. */
  private def client(respond: Request => Task[Response]): Client =
    ZClient.fromDriver(new ZClient.Driver[Any, Scope, Throwable]:
      def request(
        version: Version, method: Method, url: URL, headers: Headers, body: Body,
        sslConfig: Option[ClientSSLConfig], proxy: Option[Proxy],
      )(implicit trace: Trace): ZIO[Scope, Throwable, Response] =
        respond(Request(version, method, url, headers, body))
      def socket[Env1 <: Any](version: Version, url: URL, headers: Headers, app: WebSocketApp[Env1])(implicit
        trace: Trace, ev: Scope =:= Scope,
      ): ZIO[Env1 & Scope, Throwable, Response] = ZIO.dieMessage("no sockets")
      override def socketChannel(version: Version, url: URL, headers: Headers, config: Option[WebSocketConfig])(implicit
        trace: Trace, ev: Scope =:= Scope,
      ): ZIO[Scope, Throwable, (Response, WebSocketChannel)] = ZIO.dieMessage("no sockets")
    )

  private def answering(status: Status, body: String): Client =
    client(_ => ZIO.succeed(Response(status, body = Body.fromString(body))))

  private def atLeastWarn: UIO[Chunk[ZTestLogger.LogEntry]] =
    ZTestLogger.logOutput.map(_.filter(_.logLevel >= LogLevel.Warning))

  /** Starts a game and waits for its end. */
  private def play(chooser: ULayer[MoveChooser], first: String): IO[String, GameSnapshot] =
    (for
      service <- ZIO.service[GameService]
      started <- service.start(StartGameRequest(model.id, first))
      _       <- service.events(started.id).someOrFail("no events").flatMap(_.runDrain)
      ended   <- service.get(started.id).someOrFail("no game")
    yield ended).provideLayer(chooser ++ ModelAvailability.allCatalog >>> GameService.layer(Duration.Zero))

  private def choosing(move: Task[MoveChooser.Selection]): ULayer[MoveChooser] =
    ZLayer.succeed(new MoveChooser:
      def choose(player: Player, board: Board, modelId: String): Task[MoveChooser.Selection] = move)

  private val keys =
    TestSystem.putEnv("TYPESAFE_API_KEY", "test") *> TestSystem.putEnv("AWS_BEARER_TOKEN_BEDROCK", "test")

  private def playWith(client: Client, first: String): IO[String, GameSnapshot] =
    keys *> play(ZLayer.succeed(client) >>> MoveChooser.live, first)

  private def availability(client: Client): UIO[ModelAvailability.Snapshot] =
    keys *> ZIO.serviceWith[ModelAvailability](_.snapshot).provideLayer(ZLayer.succeed(client) >>> ModelAvailability.live)

  def spec = suite("failure logging")(
    test("a defect in a turn fails the game and is one ERROR with its cause and the game's id") {
      for
        game   <- play(choosing(ZIO.die(NullPointerException("secret detail"))), "jev")
        logged <- atLeastWarn
      yield assertTrue(
        game.status == GameStatus.Failed,
        !game.message.contains("secret detail"),
        logged.map(_.logLevel) == Chunk(LogLevel.Error),
        logged.forall(_.cause.dieOption.exists(_.isInstanceOf[NullPointerException])),
        logged.forall(_.annotations.get("gameId").contains(game.id)),
        logged.forall(_.annotations.get("model").contains(model.id)),
      )
    },
    test("a refused key is one FATAL, for either player") {
      for
        llm    <- playWith(answering(Status.Forbidden, "denied"), "llm")
        jev    <- playWith(answering(Status.Unauthorized, "denied"), "jev")
        logged <- atLeastWarn
      yield assertTrue(
        llm.status == GameStatus.Failed,
        jev.status == GameStatus.Failed,
        logged.map(_.logLevel) == Chunk(LogLevel.Fatal, LogLevel.Fatal),
        logged.forall(!_.cause.isEmpty),
      )
    },
    test("a provider's trouble that passes, and an LLM's illegal move, are WARN") {
      val illegal = MoveChooser.BedrockTurnFailure(model.label, model.id, "selected illegal column 9", Some(9))
      for
        _      <- playWith(answering(Status.TooManyRequests, "slow down"), "llm")
        _      <- playWith(answering(Status.ServiceUnavailable, "down"), "jev")
        _      <- playWith(client(_ => ZIO.fail(java.io.IOException("connection reset"))), "llm")
        _      <- play(choosing(ZIO.fail(illegal)), "llm")
        logged <- atLeastWarn
      yield assertTrue(logged.map(_.logLevel) == Chunk.fill(4)(LogLevel.Warning))
    },
    test("an answer that can't be read, and a request that's refused as wrong, are ERROR") {
      for
        _      <- playWith(answering(Status.Ok, "<html>"), "jev")
        _      <- playWith(answering(Status.BadRequest, "no such field"), "llm")
        logged <- atLeastWarn
      yield assertTrue(logged.map(_.logLevel) == Chunk.fill(2)(LogLevel.Error))
    },
    test("cancelling a game logs no failure") {
      for
        choosing <- Promise.make[Nothing, Unit]
        logged   <- (for
                      service <- ZIO.service[GameService]
                      started <- service.start(StartGameRequest(model.id, "jev"))
                      _       <- choosing.await
                      _       <- service.cancel(started.id)
                      logged  <- atLeastWarn
                    yield logged).provideLayer(
                      this.choosing(choosing.succeed(()) *> ZIO.never) ++ ModelAvailability.allCatalog >>>
                        GameService.layer(Duration.Zero))
      yield assertTrue(logged.isEmpty)
    },
    test("no model at startup because the key is refused is one FATAL; each model stays a WARN") {
      for
        snapshot <- availability(answering(Status.Forbidden, "denied"))
        logged   <- atLeastWarn
      yield assertTrue(
        snapshot.available.isEmpty,
        logged.count(_.logLevel == LogLevel.Fatal) == 1,
        logged.count(_.logLevel == LogLevel.Error) == 0,
        logged.exists(entry => entry.logLevel == LogLevel.Fatal && entry.message().contains("returned 403")),
      )
    },
    test("an availability answer that can't be read is an ERROR with its cause; a failed connection isn't") {
      for
        _          <- availability(client(_ => ZIO.fail(java.io.IOException("connection reset"))))
        errors      = ZTestLogger.logOutput.map(_.filter(_.logLevel == LogLevel.Error))
        transient  <- errors
        _          <- availability(answering(Status.Ok, "<html>"))
        unreadable <- errors
      yield assertTrue(transient.isEmpty, unreadable.nonEmpty, unreadable.forall(!_.cause.isEmpty))
    },
    test("a request's defect is one ERROR with its cause, request_id and client_ip, and the request log has them too") {
      val routes = JevLlmC4Guard(Routes(Method.GET / "boom" -> handler(ZIO.dieMessage("boom").as(Response.ok))))
      val request = Request.get(URL(Path.root / "boom"))
        .addHeader("X-Request-ID", "f9ed4675-f1c5-3513-c61a-3b3b4e25b4c0").addHeader("X-Forwarded-For", "10.0.0.1")
      for
        guard    <- JevLlmC4Guard.make(_ => ZIO.succeed(true))
        response <- routes.runZIO(request).provideSomeLayer[Scope](ZLayer.succeed(guard))
        logged   <- ZTestLogger.logOutput
        served    = logged.filter(_.message() == "Http request served")
        errors    = logged.filter(_.logLevel == LogLevel.Error)
      yield assertTrue(
        response.status == Status.InternalServerError,
        errors.size == 1,
        errors.forall(_.cause.isDie),
        served.exists(_.annotations.get("status_code").contains("500")),
        (errors ++ served).forall(_.annotations.get("request_id").contains("f9ed4675-f1c5-3513-c61a-3b3b4e25b4c0")),
        (errors ++ served).forall(_.annotations.get("client_ip").contains("10.0.0.1")),
      )
    },
  )
