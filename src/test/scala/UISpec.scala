import zio.test.*

object UISpec extends ZIOSpecDefault:
  private val rendered = UI.index(Vector(BedrockModelCatalog.Glm47Flash), None).render

  private def occurrences(value: String, fragment: String): Int =
    value.sliding(fragment.length).count(_ == fragment)

  // The page's script (`client`'s release link) and stylesheet (tailwind4s), as the server serves them
  private def resource(name: String): String =
    val in = getClass.getClassLoader.getResourceAsStream(s"public/$name")
    try String(in.readAllBytes(), java.nio.charset.StandardCharsets.UTF_8)
    finally in.close()

  private lazy val script = resource("connect-four.js")
  private lazy val css = resource("connect-four.css")

  def spec = suite("UI")(
    test("links to the GitHub repository with an accessible icon") {
      assertTrue(
        rendered.contains("href=\"https://github.com/jamesward/jev-llm-c4\""),
        rendered.contains("aria-label=\"View source on GitHub\""),
        rendered.contains("target=\"_blank\""),
        rendered.contains("rel=\"noopener noreferrer\""),
        rendered.contains("viewBox=\"0 0 16 16\""),
      )
    },
    test("mentions Bedrock only in the model selector") {
      assertTrue(
        occurrences(rendered, "Bedrock") == 1,
        rendered.contains("Bedrock model · verified standard pricing"),
        rendered.contains("every LLM turn timed and priced"),
        rendered.contains("LLM rates verified"),
        rendered.contains("matchups are cached"),
        script.contains("Cached replay"),
        !rendered.contains("Bedrock cost"),
      )
    },
    test("renders one consolidated live summary per player below the board") {
      assertTrue(
        !rendered.contains("id=\"bedrock-cost\""),
        occurrences(rendered, "id=\"jev-cost\"") == 1,
        occurrences(rendered, "id=\"llm-cost\"") == 1,
        occurrences(rendered, "id=\"jev-time\"") == 1,
        occurrences(rendered, "id=\"llm-time\"") == 1,
        occurrences(rendered, "id=\"jev-usage\"") == 1,
        occurrences(rendered, "id=\"llm-usage\"") == 1,
        rendered.indexOf("id=\"board\"") < rendered.indexOf("id=\"jev-card\""),
        rendered.indexOf("id=\"board\"") < rendered.indexOf("id=\"llm-card\""),
      )
    },
    test("opens request and response details in a safe move-history modal") {
      assertTrue(
        rendered.contains("id=\"move-details-modal\""),
        rendered.contains("id=\"move-details-request\""),
        rendered.contains("id=\"move-details-response\""),
        script.contains("data-move-turn"),
        script.contains("No request details recorded."),
        script.contains("No response details recorded."),
        occurrences(rendered, "overflow-x-auto") >= 2,
        occurrences(rendered, "min-w-0") >= 2,
        // the script builds elements and text nodes: what a game holds never becomes markup
        !script.contains("innerHTML"),
      )
    },
    test("renders rejected turns in history") {
      assertTrue(
        script.contains("Rejected"),
        script.contains("attempted column"),
        script.contains("no column returned"),
        script.contains("rejected"),
      )
    },
    test("follows a game's server-sent events") {
      assertTrue(
        script.contains("EventSource"),
        script.contains("/events"),
        script.contains("turn-start"),
        script.contains("turn-end"),
        script.contains("Could not read live game event"),
        !script.contains("setInterval("),
      )
    },
    test("links its compiled stylesheet and script, with no inline script or browser Tailwind") {
      assertTrue(
        rendered.contains("<link rel=\"stylesheet\" href=\"/static/connect-four.css\""),
        rendered.contains("src=\"/static/connect-four.js\""),
        !rendered.contains("tailwindcss"),
        !rendered.contains("text/tailwindcss"),
        !rendered.contains("onclick"),
        occurrences(rendered, "<script") == 1,
      )
    },
    test("the stylesheet has the classes of the page and of its script") {
      val pageClasses = "class=\"([^\"]*)\"".r.findAllMatchIn(rendered).flatMap(_.group(1).split(' ')).toSet
      // as a CSS selector: every character but a letter, digit, `-` or `_` escaped
      def selector(c: String) = "." + c.flatMap(ch => if ch.isLetterOrDigit || ch == '-' || ch == '_' then ch.toString else s"\\$ch")
      val missing = pageClasses.filterNot(c => css.contains(selector(c)))
      assertTrue(
        pageClasses.size > 100,
        missing.isEmpty,
        css.contains(".bg-slate-950"),
        css.contains(".piece-jev"),
        css.contains("@keyframes drop"),
        // only the script uses these
        css.contains(".line-clamp-3"),
        css.contains(".thinking-ring"),
        css.contains(".whitespace-pre-wrap"),
        css.contains(".text-rose-300"),
      )
    },
  )
