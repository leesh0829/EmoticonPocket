# Preview, composition and landscape fixes

Goal: fix user-reported blank sticker tiles, old Korean word surviving send, rename selection including extensions, app tap sharing, and unusable landscape keyboard.

WSL native Java/Gradle only. No extra dependencies, emulator, permissions or uploaded user images. Preserve imported bytes/URIs, pack membership, macros, saved themes, and portrait measured geometry. Independent image, app UI, and landscape work delegated using dispatching-parallel-agents. Root owns service composition and final integration.

- [x] Diagnose repeated image clear/rebind/layout and detached View.post feedback. Native RED 5 of6; stable shared request/cache/main Handler fix passes8.
- [x] Reproduce actual editor external-clear lastword resurrection (마지막나), stale callbacks splitting new syllables, delete resurrection, and multiline Enter action misuse. Guard local composition with current editor suffix/connection/cursor; ignore stale selection notifications; honor NO_ENTER_ACTION. Native5 pass.
- [x] Rename text includes basename only for known image suffixes; underlyingUUIDfile/URI/bytes unchanged, pack names literal. Native4 pass.
- [x] App tap displays centered floating black dim preview, original image decode bounded1024, animated playback independent, outside/X/Backdismiss retains grid; no ACTION_SEND.
- [x] Landscape stable height from viewport, approximately60% screenshotheight, centered~460dp typing rows with full toolbar; no recursive .62 shrinking. Bottom-aligned host shared across Androidversions. Repeated-measure/rotation/search tests.
- [x] Fresh focused code review and combined ./gradlew :app:testDebugUnitTest :app:assembleDebug; version0.8 APK and verification record.

Final validation:156tests,zero failures/errors/skips, APKassembled. Follow-upcoordinatecollisionregression and native-endedspan reanchor test pass. See docs/validation-0.8.txt.
