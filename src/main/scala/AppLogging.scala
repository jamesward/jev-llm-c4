import zio.*
import zio.http.*
import zio.logging.{ConsoleLoggerConfig, LogFilter, LogFormat, consoleJsonLogger}
import zio.logging.slf4j.bridge.Slf4jBridge

/**
 * The logging bootstrap (`zen-of-projects` "Production Servers"): one JSON object per event, at INFO and above, with
 * `timestamp`, `level`, `thread`, `message`, `cause` when there is one, and every log annotation as its own field. A
 * stack trace stays inside one line, which heroku-ops counts by its `level`. The SLF4J bridge sends Java libraries'
 * logs (Netty) through the same logger.
 */
object AppLogging:
  val json: ZLayer[Any, Nothing, Unit] =
    Runtime.removeDefaultLoggers >>>
      consoleJsonLogger(ConsoleLoggerConfig(jsonFormat, LogFilter.LogLevelByNameConfig(LogLevel.Info))) >>>
      Slf4jBridge.init(LogFilter.logLevel(LogLevel.Info))

  /** Puts the router's `X-Request-ID` on every log entry made while the request is handled. */
  val requestId: Middleware[Any] =
    Middleware.logAnnotate((request: Request) =>
      request.headers.get("X-Request-ID").map(LogAnnotation("request_id", _)).toSet
    )

  /**
   * Logs a handler's defect (ERROR, with its cause) and answers 500, as zio-http does, but inside the middleware applied
   * after it: zio-http logs it outside all of them, without their annotations (`request_id`, the guard's `client_ip`).
   */
  val logDefects: Middleware[Any] = new Middleware[Any]:
    def apply[Env, Err](routes: Routes[Env, Err]): Routes[Env, Err] = routes.transform(_.sandbox)

  private lazy val jsonFormat: LogFormat =
    import LogFormat.*
    label("timestamp", timestamp) |-|
      label("level", level) |-|
      label("thread", fiberId) |-|
      label("message", quoted(line)) +
      (space + label("cause", cause)).filter(LogFilter.causeNonEmpty) +
      annotations
