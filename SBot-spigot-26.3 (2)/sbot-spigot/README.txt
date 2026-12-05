SBot 6.0 - Spigot 26.3  (spigot-api 26.3-R0.1-SNAPSHOT)

BUILD
  JDK 21+ (25 recommended) and Maven:   mvn clean package   ->   target/SBot.jar
  Spigot 26.3 needs Java 25 to run. Put SBot.jar in plugins/ and restart.
  Permissions: sbot.use (default op), sbot.admin, sbot.unlimited.

Bots are vanilla mobs (Husk by default) with AI disabled that the plugin drives itself.
No NMS and no Paper API are used. WorldEdit is an optional soft-dependency (reflection).
Type /sbot commands in-game for the full command list.

OPTIONAL AI BUILDER
  Put an Anthropic API key in config.yml (ai-builder.api-key) and "/sbot build <team> <anything>"
  will be designed by Claude. Without a key, built-in generators handle houses, markets, castles,
  towers, bridges, pyramids, walls, redstone door/lamp.

SIGNS (talk to the bots)
  Control sign (you -> bots): place a sign with
      line 1: [sbot]   line 2: <team>   line 3: <command>   line 4: <arguments>
      e.g.  [sbot] / army / build / black market      [sbot] / army / formation / circle 3
    It runs when placed and every time you right-click it.
  Request sign (bots -> you): bots place "Can I get <block>?" when a build needs blocks.
      Right-click it with blocks in hand to give them (sneak = give all blocks).
      Sneak + right-click with an empty hand = "get it yourself" (turns on autogather).
  Status board: /sbot board <team>  - a sign the bots keep updated (mode, bot count, build %, missing block).
  /sbot signhelp shows this in-game.

@b SELECTOR
  Use @b instead of a team name to run a command on ALL your teams, e.g.  /sbot retreat @b   /sbot follow @b   /sbot style @b mace
  (not available for create, delete, rename, spawn, portal, build, rebuild, kit, admin - name the team there.)

RETREAT
  /sbot retreat <team>             run back to you and ignore enemies until follow/hunt/attack
  /sbot retreat <team> auto 30     each bot retreats below 30% health, returns at 90%
  Horn action:  /sbot horn <team> any retreat

NAMES
  Bots are mobs, so "usernames" are name tags. /sbot username <team> <base>  ->  base_1, base_2, ...
  /sbot namestyle <team> numbered|soldier|tagged|random|off     /sbot name <team> "<pattern with {n} {team} {rand} {rname}>"
