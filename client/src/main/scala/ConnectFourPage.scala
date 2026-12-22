import Html.*
import Js.native
import com.jamesward.tailwind4s.tw
import org.scalajs.dom
import org.scalajs.dom.Element

import scala.scalajs.js
import scala.scalajs.js.URIUtils.encodeURIComponent
import scala.util.control.NonFatal

/**
 * The page's script (`UI.index`): it starts and cancels games through the API, follows a game's events, and renders
 * it into the page's elements, found by their ids.
 */
object ConnectFourPage:

  // The page's state: what a browser script keeps between its events
  private var eventSource: Option[dom.EventSource] = None
  private var clockFrame: Option[Int] = None
  private var game: Option[Game] = None
  private var previousMoveCount = 0
  private var lastEventSequence = 0.0

  private def byId(id: String): Element = dom.document.getElementById(id)
  // the page's own elements, of the types UI.index gives them
  private def button(id: String): dom.HTMLButtonElement = byId(id).asInstanceOf[dom.HTMLButtonElement]
  private def select(id: String): dom.HTMLSelectElement = byId(id).asInstanceOf[dom.HTMLSelectElement]

  private def showError(message: String): Unit =
    val errorBox = byId("error")
    errorBox.textContent = message
    errorBox.classList.remove(tw"hidden")

  private def clearError(): Unit =
    val errorBox = byId("error")
    errorBox.classList.add(tw"hidden")
    errorBox.textContent = ""

  private def message(error: Any): String = error match
    case e: js.Error => e.message
    case other       => "" + other

  private def emptyBoard(): Unit =
    val board = byId("board")
    board.textContent = ""
    var i = 0
    while i < 42 do
      board.appendChild(View.slot("empty", drop = false))
      i += 1

  private def render(next: Game): Unit =
    val newest =
      if next.moves.length > previousMoveCount && next.moves.length > 0 then Some(next.moves(next.moves.length - 1))
      else None
    val board = byId("board")
    board.textContent = ""
    next.board.native.forEachIndexed: (row, rowIndex) =>
      row.native.forEachIndexed: (cell, columnIndex) =>
        val drop = newest.exists(m => m.outcome == "Played" && m.row.contains(rowIndex) && m.column.contains(columnIndex))
        board.appendChild(View.slot(cell, drop))
    previousMoveCount = next.moves.length
    byId("status").textContent = (if next.cachedReplay.contains(true) then "Cached replay · " else "") + next.message
    byId("model-label").textContent = next.modelLabel
    byId("model-pricing").textContent =
      "$" + next.inputUsdPerMillion + " input · $" + next.outputUsdPerMillion + " output per 1M tokens"
    byId("move-count").textContent = "" + next.moves.length + (if next.moves.length == 1 then " turn" else " turns")
    byId("cancel").classList.toggle(tw"hidden", next.status != "Thinking")
    button("start").disabled = next.status == "Thinking"

    js.Array("jev", "llm").native.forEach: name =>
      val active = next.currentPlayer.exists(_.toLowerCase == name)
      val card = byId(name + "-card")
      card.classList.toggle(tw"thinking-ring", active)
      card.classList.toggle(tw"ring-2", active)
      card.classList.toggle(tw"ring-indigo-400/50", active)
      val moves = next.moves.native.filter(_.player.toLowerCase == name)
      val total = moves.native.reduce[Double]((sum, m) => sum + m.durationMs, 0)
      val inputTokens = moves.native.reduce[Int]((sum, m) => sum + m.inputTokens, 0)
      val outputTokens = moves.native.reduce[Int]((sum, m) => sum + m.outputTokens, 0)
      val cost = if name == "llm" then next.bedrockCostUsd else next.jevCostUsd
      byId(name + "-time").textContent = "" + moves.length + " turns · " + View.seconds(total)
      byId(name + "-usage").textContent = "" + inputTokens + " input · " + outputTokens + " output tokens"
      byId(name + "-cost").textContent = View.money(cost)

    val history = byId("history")
    if next.moves.length == 0 then replace(history, js.Array(View.waiting))
    else replace(history, next.moves.native.slice().native.reverse().native.map(m => View.turn(m): Child))

    val dot = if View.terminal(next.status) then tw"bg-slate-500" else tw"bg-emerald-400 animate-pulse"
    replace(byId("connection"), View.connection(next.status, dot))
    updateClock(next)

  private def updateClock(next: Game): Unit =
    clockFrame.foreach(dom.window.cancelAnimationFrame)
    val clock = byId("turn-clock")
    next.turnStartedAtMs.toOption.filter(_ => next.status == "Thinking") match
      case None => clock.classList.add(tw"hidden")
      case Some(startedAt) =>
        clock.classList.remove(tw"hidden")
        def tick(): Unit =
          clock.textContent = View.seconds(math.max(0, js.Date.now() - startedAt))
          clockFrame = Some(dom.window.requestAnimationFrame(_ => tick()))
        tick()

  private def closeEvents(): Unit =
    eventSource.foreach(_.close())
    eventSource = None

  private def connectEvents(gameId: String): Unit =
    closeEvents()
    val source = new dom.EventSource("/api/games/" + encodeURIComponent(gameId) + "/events")
    eventSource = Some(source)
    def current: Boolean = eventSource.exists(_ eq source)
    def following: Boolean = current && game.exists(_.id == gameId)
    def receive(event: dom.MessageEvent): Unit =
      try
        if following then
          val update = js.JSON.parse("" + event.data).asInstanceOf[GameUpdate]
          if update.game.id == gameId && update.sequence > lastEventSequence then
            lastEventSequence = update.sequence
            game = Some(update.game)
            render(update.game)
            if View.terminal(update.game.status) then
              source.close()
              if current then eventSource = None
      catch case NonFatal(_) => showError("Could not read live game event")
    source.addEventListener[dom.MessageEvent]("turn-start", event => receive(event))
    source.addEventListener[dom.MessageEvent]("turn-end", event => receive(event))
    source.onopen = _ => if current then clearError()
    source.onerror = _ =>
      if following && !game.exists(g => View.terminal(g.status)) then
        replace(byId("connection"), View.connection("Reconnecting", tw"bg-amber-400 animate-pulse"))

  private def showMoveDetail(elementId: String, value: js.UndefOr[String], fallback: String, isJev: Boolean): Unit =
    val element = byId(elementId)
    // an empty detail is one not recorded
    val content = value.filter(!_.isEmpty).getOrElse(fallback)
    element.classList.toggle(tw"whitespace-pre", isJev)
    element.classList.toggle(tw"whitespace-pre-wrap", !isJev)
    element.classList.toggle(tw"break-words", !isJev)
    element.textContent = if isJev then JsonFormat.prettyJson(content) else content

  private def openMoveDetails(move: Move): Unit =
    byId("move-details-title").textContent =
      move.player + " · turn " + move.turn + (if move.outcome == "Rejected" then " · rejected" else "")
    val isJev = move.player == "Jev"
    showMoveDetail("move-details-request", move.requestDetails, "No request details recorded.", isJev)
    showMoveDetail("move-details-response", move.responseDetails, "No response details recorded.", isJev)
    val modal = byId("move-details-modal")
    modal.classList.remove(tw"hidden")
    modal.classList.add(tw"flex")

  private def closeMoveDetails(): Unit =
    val modal = byId("move-details-modal")
    modal.classList.add(tw"hidden")
    modal.classList.remove(tw"flex")

  private def post(url: String, json: js.UndefOr[String] = js.undefined): js.Promise[dom.Response] =
    val init = new dom.RequestInit {}
    init.method = dom.HttpMethod.POST
    json.foreach: body =>
      val headers = js.Dictionary.empty[String]
      headers("content-type") = "application/json"
      init.headers = headers
      init.body = body
    dom.fetch(url, init)

  private def start(): Unit =
    clearError()
    closeEvents()
    previousMoveCount = 0
    lastEventSequence = 0
    button("start").disabled = true
    def failed(message: String): Unit =
      button("start").disabled = false
      showError(message)
    val request = js.JSON.stringify(js.Dynamic.literal(modelId = select("model").value, firstPlayer = select("first-player").value))
    post("/api/games", request).`then`[Unit]: response =>
      response.json().`then`[Unit]: payload =>
        if !response.ok then failed(payload.asInstanceOf[ApiError].error.filter(!_.isEmpty).getOrElse("Could not start game"))
        else
          val started = payload.asInstanceOf[Game]
          game = Some(started)
          render(started)
          connectEvents(started.id)
      : Unit | js.Thenable[Unit]
    .`catch`[Unit](e => failed(message(e)))

  private def cancel(running: Game): Unit =
    val cancelButton = button("cancel")
    cancelButton.disabled = true
    post("/api/games/" + encodeURIComponent(running.id) + "/cancel").`then`[Unit]: response =>
      if !response.ok then showError("Could not cancel game")
      else
        response.json().`then`[Unit]: payload =>
          val next = payload.asInstanceOf[Game]
          game = Some(next)
          render(next)
          if View.terminal(next.status) then closeEvents()
      : Unit | js.Thenable[Unit]
    .`catch`[Unit](e => showError(message(e)))
    .`then`[Unit](_ => cancelButton.disabled = false)

  def main(args: Array[String]): Unit =
    byId("history").addEventListener("click", (event: dom.Event) =>
      event.target match
        case target: Element =>
          for
            turnButton <- Option(target.closest("[data-move-turn]"))
            current <- game
            move <- current.moves.native.find(m => "" + m.turn == turnButton.getAttribute("data-move-turn")).toOption
          do openMoveDetails(move)
        case _ => ()
    )
    byId("move-details-close").addEventListener("click", (_: dom.Event) => closeMoveDetails())
    byId("move-details-modal").addEventListener("click", (event: dom.Event) =>
      if event.target eq event.currentTarget then closeMoveDetails())
    dom.document.addEventListener("keydown", (event: dom.KeyboardEvent) => if event.key == "Escape" then closeMoveDetails())
    byId("game-form").addEventListener("submit", (event: dom.Event) =>
      event.preventDefault()
      start())
    byId("cancel").addEventListener("click", (_: dom.Event) => game.foreach(cancel))
    emptyBoard()
