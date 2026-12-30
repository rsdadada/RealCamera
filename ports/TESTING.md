# Testing the client ports

[Build instructions](README.md) · [Exact test dependencies](qa/mods.lock.json)

The GitHub workflow generates projects, runs the unit tests and checks the installable jars. The following **graphical** tests run separately on a local desktop. They start the game, open an integrated server and enter a creative superflat world. Their driver is a separate mod. The Real Camera jar in each test is the output of the ordinary build.

## Running the clients

Build the versions first. The complete matrix uses Windows x64, an interactive session, a graphics driver supported by the game and JDKs 17, 21 and 25. Set `JAVA17_HOME`, `JAVA21_HOME` and `JAVA25_HOME` for nonstandard JDK locations. Make the corresponding game assets and libraries available locally by running those game versions in your launcher first. The standalone launcher uses the cached official game jar, its manifest, the checked Forge or NeoForge installer and local libraries. Fabric uses Loom's production client task.

The driver creates its own instance folders below `build/`. It sets its own options and controls only the test player. It uses a local test name with no online session. Keep the client window visible and avoid interacting with test worlds. No login, personal saves, accounts or game settings are needed. Optional compatibility mods come from Modrinth and are verified against SHA-512 pins. Supply resource packs, shaders and YSM or OpenYSM yourself if you want to run those tests. They stay local.

```shell
python ports/tests/test_ports.py
python ports/qa/matrix.py 1.21.11 26.4.1
python ports/qa/matrix.py all --profile minimal --profile mods --profile menu --profile first-person --profile freecam --profile movement --resume
python ports/package.py all --require-run minimal --require-run mods
```

| Profile | Checks |
|---|---|
| `minimal` | Real Camera and the required loader dependencies only |
| `mods` | Cloth Config, Mod Menu on Fabric and the per-version profile, including CPM when available |
| `menu` | Mod Menu on Fabric with Cloth Config absent. Invoke the config factory and check its result. |
| `first-person` | Add First-person Model to the compatibility profile without CPM |
| `freecam` | Switch to Freecam, check that Real Camera suspends, switch back and check that the binding recovers |
| `movement` | Walk with an iron sword, crouch, change the crouch rule, resume, jump and check the camera. Where available, exercise the animation libraries, Better Combat, ParCool or Pehkui. Check half scale and restoration with Pehkui. |

The first two profiles are the default. The matrix skips optional profiles where no fixture is pinned. Every ordinary run checks both F6 transitions, a bound target while looking down, dynamic crosshair projection and a hit, hiding the body, classic mode, third person, the model editor and the settings screen when available. The editor checks a live hide-rule draft, changing tabs, export without committing and applying the edit once. The movement profile has its own route.

Results go to `build/proof/<game>-<loader>/<label>/result.json` alongside screenshots. They include observed events, installed jar hashes and non-authentication errors for review. A successful process exit is insufficient. The driver must reach the end of its assertions. Reusing an ordinary matrix result also requires matching Real Camera and companion mod hashes and intact screenshots. Use `--resume` for interrupted runs. Omit it when changing a probe.

## Regression cases

### 1.21.11 and 1.20.1 model binding

[The report on #242](https://github.com/xTracr/RealCamera/pull/242#issuecomment-5729452131) describes a blank model editor with YSM. The test uses a local OpenYSM Fabric 2.6.5.9 build with the built-in astronaut model. It checks the model ID, preview geometry and selected faces, writes a binding in the test instance, reloads the configuration and turns the camera. A second client must find the same binding without reopening the editor.

```shell
python ports/qa/packaged.py 1.21.11 fabric --pack --mod "path/to/openysm.jar" --ysm-test --label ysm
python ports/qa/packaged.py 1.21.11 fabric --pack --mod "path/to/openysm.jar" --ysm-reopen --label ysm-restart
```

The probe also checks for ETF state stack errors when another entity is visible. This test concerns the specific Fabric build above. CPM checks use the normal player and do not cover all possible user models.

On 1.20.1, test with the appropriate loader build of OpenYSM 2.6.6.6. Omit `--pack` to check the model with just its required dependencies. Repeat with `--pack` for the Iris or Oculus profile.

```shell
python ports/build.py 1.20.1
python ports/qa/packaged.py 1.20.1 forge --standalone --mod "path/to/openysm-forge.jar" --ysm-test --label ysm
python ports/qa/packaged.py 1.20.1 forge --standalone --mod "path/to/openysm-forge.jar" --ysm-reopen --label ysm-restart
```

The test selects the front and top surfaces separately, checks the selected model and binding ID, and requires a zero roll offset. A vanilla player texture, empty geometry or a fallback binding fails the test. Use different labels for different jars. Keep the same model and mod set between a save and its restart. For the historical 1.20.1 Forge YSM 1.1.5 Hotfix 2 build, add `--ysm-legacy` on both runs to select the original `wine_fox` model. Always record the actual model mod and version alongside the result.

### EMF, Iris and vertical motion

Use Detailed Animations Reworked x Just Expressions V1.15 with EMF 3.1 or 3.1.1 and ETF 7.1 for the historical case. On clients that require the newer pack format fields, the driver copies the declared range to `min_format` and `max_format` in a **temporary copy** of `pack.mcmeta`. The animation expressions and the original zip are unchanged. For the newer EMF versions use Detailed Animations V0.19. The shader used for these checks is Complementary Reimagined r5.8.1.

```shell
python ports/build.py 1.21.1
python ports/qa/packaged.py 1.21.1 neoforge --standalone --pack --emf 3.1.1 --flight "path/to/V1.15.zip" --shader "path/to/shader.zip" --label flight
python ports/qa/packaged.py 1.21.11 fabric --pack --emf 3.1.1 --flight "path/to/V1.15.zip" --shader "path/to/shader.zip" --label flight
python ports/qa/packaged.py 26.4.1 neoforge --standalone --pack --flight "path/to/V0.19.zip" --shader "path/to/shader.zip" --omit not-enough-animations --omit 3dskinlayers --omit immediatelyfast --omit lithium --label flight
```

Omit `--shader` to keep Iris installed with shaders disabled. Also pass `--omit iris` to remove Iris. To isolate an interaction, add `--control` to run third person with Real Camera absent, or `--release "path/to/old.jar"` to measure the old mod. Use distinct labels. Baselines record the symptom even if its magnitude would fail the candidate checks.

The driver walks and crouches first to activate height tracking. It ascends, stops, descends and stops again over 120 ticks, first in third person and then looking down in first person. It records every measured pose in `flight.csv`. For V1.15 the displacement metric is the largest absolute departure of either leg pivot from its normal 12-unit offset from the torso. The limit is six model units. V0.19 can leave the pivots at rest, so the test also checks its vertical velocity expression. A frozen animation cannot pass. Camera sampling and each enabled shadow pass must leave the player's variable map unchanged.

### Performance comparisons

```shell
python ports/qa/bench.py 1.21.11 fabric "path/to/previous.jar" --pack --label mods-abba
python ports/qa/bench.py 1.21.11 fabric "path/to/previous.jar" --pack --emf 3.1.1 --animation "path/to/V1.15.zip" --shader "path/to/shader.zip" --label animated-abba
```

One round launches four clients in old, new, new, old order. Each measures bound, off, off, bound, with a two-second warmup before each ten-second window. Results report medians of the window percentiles, render-thread CPU time and allocated bytes per frame. Per-window data and comparison hashes are in `build/proof/<game>-<loader>/<label>.json`. Do not compare absolute FPS across game versions. Different scenes, shaders, render distances, hardware, JVMs and thermal conditions can change the result.
