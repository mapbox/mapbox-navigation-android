# Layer Architecture Overview

**Diagram:** `01_layer_overview.svg`

## Purpose

This diagram shows how the Navigation SDK for Android divides into horizontal layers at release line `3.39`, where each layer depends only on the layers below it. This keeps high-level route and trip logic isolated from native-engine details, so the SDK stays testable and its public surface stays stable across native-engine changes.

---

## Layers (top to bottom)

### Calling App
**What it does:** The integrator's Android application. Not part of this SDK; shown as the outside actor that consumes it.

### UI Libraries
**What it does:** Map rendering, camera control, and turn-by-turn UI, built on top of Core.

Contains: `ui-base`, `ui-maps`, `ui-utils`, `ui-components`, `android-auto-components`.

### Core Libraries
**What it does:** Route state, native-engine bridging, trip data, and shared utilities. The layer every other in-scope library ultimately depends on.

Contains: `libnavigation-android`, `navigation`, `navigator`, `base`, `utils`, `tripdata`, `voice`, `copilot`, `metrics`, `notification`, `search`, `driver-notification`.

### Optional Libraries (side branch)
**What it does:** Product features an integrator opts into individually, such as EV routing (including the on-device EV planner packaging), ADASIS, the coordination UI layer, MapGPT, road camera, weather, audio, the compose wrappers, and the Android Auto virtual display. Each depends on Core directly; they do not form their own layer because no integrator is expected to take all of them.

### Native Bindings
**What it does:** The modules that declare a bound native SDK directly in their `build.gradle`. In the public tree these are `navigator` (the JNI bridge, no public API of its own) and `base`. In the internal tree, `coordination`, `coordination-full-hd`, `datainputs`, `roadcam` and `libnavigation-compose-core` also declare Navigation Native or Nav SDK C++ directly. See `04_native_bridge.md`.

### Bound Mapbox SDKs (external)
**What it does:** Mapbox native and platform libraries this SDK binds but does not design.

At Navigation SDK `3.39`: Maps SDK `11.39.0`, Navigation Native `324.39.0`, Core Common `24.39.0`, Nav SDK C++ `0.39.0`, Search SDK `2.39.0`, Mapbox Java SDK `7.10.1`.

---

## Key Design Rule

> **Dependencies flow downward only.** Layers depend downward, with one exception: the shared UI base. Optional libraries depend on Core; Core never depends on Optional. Three Core libraries use the UI layer: `tripdata` and `voice` declare `ui-base`, and `libnavigation-android` aggregates `ui-maps`. Native SDKs are bound by the named set of modules in `04_native_bridge.md`; every other library reaches native code through them.
