enablePlugins(JavaAppPackaging)

name := "jev-llm-connect-four"

scalaVersion := "3.10.1"

libraryDependencies ++= Seq(
  "com.jamesward" %% "zio-bedrock" % "0.2.2",
  "com.jamesward" %% "zio-decisions" % "0.2.1",
  "com.jamesward" %% "zio-http-guard" % "0.4.0",

  "org.webjars.npm" % "tailwindcss__browser" % "4.3.4" % WebJar,

  "dev.zio" %% "zio-test" % ("dev.zio" %% "zio").version % Test,
  "dev.zio" %% "zio-test-sbt" % ("dev.zio" %% "zio").version % Test,
)

fork := true

Compile / mainClass := Some("Main")

addCommandAlias("dev", "~runReload")

// Agent Skills are extracted for coding agents and stay off the application classpath.
skillsJarsOutputDir := Some(file(".kiro/skills"))
libraryDependencies += "com.jamesward" % "skills" % "0.0.33" % Skills

scalacOptions ++= Seq(
  "-deprecation",
  "-Werror",
)
scalacOptions += "-language:strictEquality"
// Test sources compare many library types (Either, Chunk, Duration) without CanEqual evidence.
Test / scalacOptions -= "-language:strictEquality"

// sbt-dotenv: the forked test JVM gets `.env`'s variables (TYPESAFE_API_KEY), so the live
// integration specs run locally; `.env` is gitignored.
Test / envFileName := ".env"
Test / envVars := (Test / envFromFile).value
