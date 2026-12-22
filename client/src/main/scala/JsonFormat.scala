import Js.native

import scala.scalajs.js

/** Jev's request and response details, indented, with arrays of plain values on one line. */
object JsonFormat:

  private def stringify(value: js.Any): String = js.JSON.stringify(value)

  private def primitive(value: js.Any): Boolean = value == null || js.typeOf(value) != "object"

  def formatJsonValue(value: js.Any, depth: Int): String =
    val indentation = "  ".repeat(depth)
    val childIndentation = "  ".repeat(depth + 1)
    value match
      case items: js.Array[js.Any] @unchecked =>
        if items.native.every(item => primitive(item)) then "[" + items.native.map(item => stringify(item)).join(", ") + "]"
        else
          "[\n" + items.native.map(item => childIndentation + formatJsonValue(item, depth + 1)).join(",\n") +
            "\n" + indentation + "]"
      case _ if !primitive(value) =>
        val fields = value.asInstanceOf[js.Dictionary[js.Any]]
        val keys = js.Object.keys(value.asInstanceOf[js.Object])
        if keys.length == 0 then "{}"
        else
          "{\n" + keys.native.map(key => childIndentation + stringify(key) + ": " + formatJsonValue(fields(key), depth + 1))
            .join(",\n") + "\n" + indentation + "}"
      case _ => stringify(value)

  /** `value` formatted, if it's JSON; else as it is. */
  def prettyJson(value: String): String =
    try formatJsonValue(js.JSON.parse(value), 0)
    catch case _: js.JavaScriptException => value
