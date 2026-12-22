// The server (this root project) and its page script (`client`, Scala.js, not published). sbt 2 applies this file's
// bare settings to every project, so the server's own settings are on `root` below.

scalaVersion := "3.10.1"

// Agent Skills are extracted for coding agents and stay off the application classpath.
skillsJarsOutputDir := Some(file(".kiro/skills"))
libraryDependencies += "com.jamesward" % "skills" % "0.0.34" % Skills

scalacOptions ++= Seq(
  "-deprecation",
  "-Werror",
)
scalacOptions += "-language:strictEquality"
// Test sources compare many library types (Either, Chunk, Duration) without CanEqual evidence.
Test / scalacOptions -= "-language:strictEquality"

lazy val client = (project in file("client"))
  .enablePlugins(ScalaJSPlugin, Tailwind4sPlugin)

lazy val root = (project in file("."))
  .enablePlugins(JavaAppPackaging, Tailwind4sPlugin)
  .aggregate(client)
  .settings(
    name := "jev-llm-connect-four",
    libraryDependencies ++= Seq(
      "com.jamesward" %% "zio-bedrock" % "0.2.2",
      "com.jamesward" %% "zio-decisions" % "0.2.1",
      "com.jamesward" %% "zio-http-guard" % "0.4.2",

      "dev.zio" %% "zio-test" % ("dev.zio" %% "zio").version % Test,
      "dev.zio" %% "zio-test-sbt" % ("dev.zio" %% "zio").version % Test,
    ),
    fork := true,
    Compile / mainClass := Some("Main"),
    // sbt-dotenv: the forked test JVM gets `.env`'s variables (TYPESAFE_API_KEY), so the live
    // integration specs run locally; `.env` is gitignored.
    Test / envFileName := ".env",
    Test / envVars := (Test / envFromFile).value,
    // The page's stylesheet, compiled by tailwind4s from src/main/tailwind/connect-four.css for the classes of the
    // page and of its script, is the resource `public/connect-four.css`. The script, linked for release from
    // `client`, is the resource `public/connect-four.js` (and so also scanned for classes).
    Compile / unmanagedResourceDirectories +=
      (client / Compile / fullLinkJS / scalaJSLinkerOutputDirectory).value.getParentFile,
    Compile / unmanagedResources := (Compile / unmanagedResources).dependsOn(client / Compile / fullLinkJS).value,
    // The stylesheet's scan reads the linked script itself, after linking: from a clean build the resource listing
    // it otherwise takes the script from can be made before `fullLinkJS` writes it, and the classes only the script
    // uses were missing (CI, 2026-12-22)
    Compile / tailwind4sScan := {
      val _ = (client / Compile / fullLinkJS).value
      (Compile / tailwind4sScan).value :+ (client / Compile / fullLinkJS / scalaJSLinkerOutputDirectory).value / "connect-four.js"
    },
  )

addCommandAlias("dev", "~runReload")
