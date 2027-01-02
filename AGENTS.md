## Agent Skills (SkillsJars)

This project declares Agent Skills as build-only dependencies in the sbt plugin's `Skills` configuration. Before working, extract them with:

```bash
./sbta extractSkillsJars
```

The generated skills are written under `.kiro/skills/`. Read relevant `SKILL.md` files there and follow their guidance. The generated directory is ignored because it can be reproduced from the pinned dependency in `build.sbt`.

## Agent tooling

- Follow the `zen-of-projects` Skill (extract with `./sbta extractSkillsJars` into the gitignored `.kiro/skills/`); this file records only project-specific facts and exceptions.
- For Scala 3 and ZIO code (writing or reviewing it), follow `zen-of-scala`.
- For design, domain modeling, effects and testing strategy, follow `zen-of-james`.
- Validation: `./sbta "Test / compile; testFull; stage"`.
- MCP server `sbta` (this build's `./sbta --mcp`, configured in `.mcp.json` and `.kiro/settings/mcp.json`, approved in `.claude/settings.json`): use it for all sbt work: `compile`, `test` (`full` for all), `run`, `check` after editing Scala 3 sources, `glob-search` / `inspect` / `symbol-location` for symbols, `sbt-task` for any other command. Its tools are deferred in Claude Code: load them with ToolSearch (search `sbta`). If it's unavailable, say so and use `./sbta <command>`. Logs: `project/target/sbta/mcp.log`.
- Projects: the server is the root project (its settings are on `root` in `build.sbt`, since sbt 2 applies that file's bare settings to every project); `client/` (own `build.sbt`) is the page's script, Scala.js, not published. Heroku builds the root project, so no `SBT_PROJECT` is needed.
- Page assets: Tailwind classes are `tw"…"` (sbt-tailwind4s), checked when they compile against the theme in `src/main/tailwind/connect-four.css` (its `@theme`, base rules and the board's `@utility` classes), and compiled into the resource `public/connect-four.css`. The page script is `client`'s release link (`fullLinkJS`), the resource `public/connect-four.js`; `client` checks its classes against the server's theme and compiles no stylesheet (`tailwind4sCompile / skip`), and the server's stylesheet gets its classes from the linked script. `Main` serves both as `/static/…` (no-cache). The script finds the page's elements by id and `data-move-turn`; its facades (`client/src/main/scala/Api.scala`) mirror `GameSnapshot`, `MoveRecord` and `GameEvent`'s JSON: change them together. It uses `js.Array` and JavaScript's own methods (`Js.native`), not Scala collections, to keep the script small. sbt 2 caches `fullLinkJS` without its linker configuration: after changing that, `client/clean` (and change a source) to relink.
- Maintenance routine: `.factory/MAINTENANCE.md` (weekly), following the `zen-of-projects` Skill.

## Production

- Heroku app `jev-llm-c4`, https://jev-llm-c4.jamesward.dev. Deploys from `main`.
- Logs: JSON, one event per line, at INFO and above (`AppLogging.json`, zio-logging with the SLF4J bridge, installed as `Main`'s `bootstrap`). The request log and the router's `X-Request-ID` as `request_id` are inside the guard (`JevLlmC4Guard.apply`), and so is `AppLogging.logDefects`: a request's defect is one ERROR with its cause and `request_id`.
- Log levels (heroku-ops alerts on one FATAL or a run of ERRORs): a failed game is one line, `Game failed`, with `gameId`, `model` and the cause (`GameService`), at FATAL for a refused key, WARN for what passes by itself (throttling, timeouts, a provider's 5xx) or an LLM's illegal move, ERROR for the rest, defects included (`MoveChooser.jevLogLevel`, `llmLogLevel`). No LLM model available at startup is a FATAL (`ModelAvailability.logResolution`). ZIO logs a fiber that dies only at DEBUG, so a forked fiber has to handle its whole cause.
- Guard: zio-http-guard (`JevLlmC4Guard`) is outermost on every route. `POST /api/games` that would compute a game (not a cached replay: each computed game is paid Bedrock and Jev calls, one per move) is budgeted per client by `GUARD_GAME_NEW_KEYS_PER_CLIENT` (default 5) per `GUARD_GAME_NEW_KEYS_WINDOW` (default 10m), then `429`; a start whose body can't be decoded counts. Cached replays and every other route aren't budgeted. Scanner probes (`Probe.suspectPath`, judged without `.well-known` segments) are a `404` that flags the client; client hints are checked. `GET /api/health` always passes. Other thresholds and the mode are zio-http-guard's `GUARD_*` vars. `GameService` still bounds computed games across all clients (4 at once, 8 per minute). Tests: `JevLlmC4GuardSpec`.

## Exceptions to `zen-of-projects`

- `-language:strictEquality` applies to main sources only (`Test / scalacOptions` removes it). The tests compare `Either`, `Chunk`, `Duration`, and similar library types that have no `CanEqual` evidence; migrating them is deferred.
