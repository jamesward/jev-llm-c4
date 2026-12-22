import scala.scalajs.js

// The server's JSON as the page reads it: `ConnectFour.GameSnapshot`, `MoveRecord` and `GameEvent` (a `None` is left
// out, so it's `js.UndefOr`; a `Player` is its case name, `Jev` or `Llm`). Change them together.

@js.native
trait Move extends js.Object:
  val turn: Int = js.native
  val player: String = js.native
  val column: js.UndefOr[Int] = js.native
  val row: js.UndefOr[Int] = js.native
  val outcome: String = js.native
  val durationMs: Double = js.native
  val note: String = js.native
  val inputTokens: Int = js.native
  val outputTokens: Int = js.native
  val estimatedCostUsd: Double = js.native
  val requestDetails: js.UndefOr[String] = js.native
  val responseDetails: js.UndefOr[String] = js.native

@js.native
trait Game extends js.Object:
  val id: String = js.native
  val modelLabel: String = js.native
  val inputUsdPerMillion: Double = js.native
  val outputUsdPerMillion: Double = js.native
  val bedrockCostUsd: Double = js.native
  val jevCostUsd: Double = js.native
  /** Rows top to bottom, each cell `empty`, `jev` or `llm`. */
  val board: js.Array[js.Array[String]] = js.native
  val status: String = js.native
  val currentPlayer: js.UndefOr[String] = js.native
  val moves: js.Array[Move] = js.native
  val message: String = js.native
  val turnStartedAtMs: js.UndefOr[Double] = js.native
  val cachedReplay: js.UndefOr[Boolean] = js.native

@js.native
trait GameUpdate extends js.Object:
  val sequence: Double = js.native
  val game: Game = js.native

@js.native
trait ApiError extends js.Object:
  val error: js.UndefOr[String] = js.native
