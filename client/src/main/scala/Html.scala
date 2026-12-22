import Js.native
import org.scalajs.dom
import org.scalajs.dom.{Element, Node}

import scala.scalajs.js

/**
 * Elements built from Scala: `el("li", js.Array(cls(tw"p-3"), attr("data-move-turn", "3")), js.Array("text", child))`.
 * Text is text nodes, never HTML, so what a game holds (a model's note) can't become markup. `js.Array(…)` links to a
 * JavaScript array literal; a Scala `…*` would bring Scala's collections into the script.
 */
object Html:

  /** What an element gets: an attribute or its class. */
  enum Attr:
    case Plain(name: String, value: String)
    case Class(value: String)

  /** An element's content: a node or text. */
  type Child = Node | String

  def cls(a: String, b: String = "", c: String = ""): Attr =
    Attr.Class(js.Array(a, b, c).native.filter(s => !s.isEmpty).join(" "))
  def attr(name: String, value: String): Attr = Attr.Plain(name, value)

  private val none = js.Array[Attr]()

  def el(tag: String, attrs: js.Array[Attr] = none, children: js.Array[Child] = js.Array()): Element =
    val e = dom.document.createElement(tag)
    attrs.native.forEach:
      case Attr.Plain(n, v) => e.setAttribute(n, v)
      case Attr.Class(v)    => e.setAttribute("class", v)
    append(e, children)
    e

  /** `el` with text alone. */
  def text(tag: String, attrs: js.Array[Attr], s: String): Element = el(tag, attrs, js.Array(s))

  def append(e: Element, children: js.Array[Child]): Unit =
    children.native.forEach:
      case n: Node   => e.appendChild(n)
      case s: String => e.appendChild(dom.document.createTextNode(s))

  def replace(e: Element, children: js.Array[Child]): Unit =
    e.textContent = ""
    append(e, children)
