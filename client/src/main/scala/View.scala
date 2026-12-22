import Html.*
import Js.native
import com.jamesward.tailwind4s.tw
import org.scalajs.dom.Element

import scala.scalajs.js
import scala.scalajs.js.JSNumberOps.*

/** What the page shows of a game: its board's slots, its turns, and how they're written. */
object View:

  def seconds(ms: Double): String = (ms / 1000).toFixed(1) + "s"
  def money(value: Double): String = "$" + value.toFixed(6)
  def terminal(status: String): Boolean =
    status == "Won" || status == "Draw" || status == "Failed" || status == "Cancelled"

  private def piece(cell: String): String = cell match
    case "jev" => tw"piece-jev"
    case "llm" => tw"piece-llm"
    case _     => tw"piece-empty"

  /** A board slot holding `cell`, dropping into place when it's the newest move. */
  def slot(cell: String, drop: Boolean): Element =
    el("div", js.Array(cls(tw"slot aspect-square rounded-full p-[7%]")), js.Array(
      el("div", js.Array(cls(piece(cell), if drop then tw"drop" else "", tw"h-full w-full rounded-full")))))

  def waiting: Element =
    text("li", js.Array(cls(tw"rounded-xl border border-dashed border-white/10 p-4 text-center text-sm text-slate-600")),
      "Waiting for the opening move…")

  /** A turn in the history, with its button (`data-move-turn`) for the request and response. */
  def turn(m: Move): Element =
    val jev = m.player == "Jev"
    val rejected = m.outcome == "Rejected"
    val durationColor = if rejected then tw"text-red-300" else if jev then tw"text-amber-300" else tw"text-rose-300"
    val usage = js.Array[String]()
    if m.inputTokens != 0 then usage.push("" + m.inputTokens + " input")
    if m.outputTokens != 0 then usage.push("" + m.outputTokens + " output")
    if m.estimatedCostUsd > 0 then usage.push(money(m.estimatedCostUsd))
    val marker =
      if rejected then
        text("span", js.Array(cls(tw"flex h-4 w-4 items-center justify-center rounded-full bg-red-500/20 text-[10px] font-bold text-red-300")), "×")
      else el("span", js.Array(cls(tw"h-3 w-3 rounded-full", if jev then tw"piece-jev" else tw"piece-llm")))
    val location =
      if rejected then "Rejected" + m.column.fold(" · no column returned")(column => " · attempted column " + column)
      else "Column " + m.column + " · row " + m.row
    val who = js.Array[Child](marker, text("strong", js.Array(cls(tw"text-sm")), m.player),
      text("span", js.Array(cls(tw"text-xs text-slate-600")), "#" + m.turn))
    if rejected then
      who.push(text("span", js.Array(cls(tw"rounded bg-red-500/15 px-1.5 py-0.5 text-[9px] font-bold uppercase tracking-wide text-red-300")), "Rejected"))
    el("li", js.Array(cls(tw"rounded-xl border", if rejected then tw"border-red-500/25 bg-red-950/15" else tw"border-white/5 bg-black/15", tw"p-3")), js.Array(
      el("div", js.Array(cls(tw"flex items-center justify-between gap-2")), js.Array(
        el("div", js.Array(cls(tw"flex items-center gap-2")), who),
        text("span", js.Array(cls(tw"font-mono text-sm font-bold", durationColor)), seconds(m.durationMs)))),
      text("p", js.Array(cls(tw"mt-1 text-xs", if rejected then tw"text-red-300" else tw"text-slate-400")), location),
      text("p", js.Array(cls(tw"mt-1 line-clamp-3 text-xs text-slate-500")), m.note),
      text("div", js.Array(cls(tw"mt-1 text-[10px] text-slate-600")), usage.join(" · ")),
      text("button", js.Array(attr("type", "button"), attr("data-move-turn", "" + m.turn),
        cls(tw"mt-2 text-[10px] font-semibold text-indigo-300 hover:text-indigo-200")), "Request / response")))

  /** The connection's dot and the game's status. */
  def connection(status: String, dot: String): js.Array[Child] =
    js.Array(el("span", js.Array(cls(tw"h-2 w-2 rounded-full", dot))), " " + status)
