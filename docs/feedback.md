<!--
Copyright 2026 Stanislav Makarov

Licensed under the Apache License, Version 2.0 (the "License");
you may not use this file except in compliance with the License.
You may obtain a copy of the License at

    http://www.apache.org/licenses/LICENSE-2.0

Unless required by applicable law or agreed to in writing, software
distributed under the License is distributed on an "AS IS" BASIS,
WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
See the License for the specific language governing permissions and
limitations under the License.
-->

# Feedback

Feedback is a UI reaction attached to a successful invoke action. It is not
a scenario step, domain notification, or persisted scenario value.

The normative YAML fields are in
[Scenario DSL: invoke feedback](scenario-dsl.md#62-invoke-feedback).

## Sources and priority

Feedback can come from the invoke action:

```yaml
action:
  type: invoke
  name: save
  toast:
    type: success
    message: profile.saved
    channel: inline
  sticker:
    pool: profile.saved
```

Or from its controller:

```java
@Action("save")
ControllerResult save() {
    profileService.save();
    return ControllerResult.stay()
            .withToast(Toast.success("profile.saved").inline())
            .withSticker(Sticker.pool("profile.saved"));
}
```

Controller feedback overrides YAML independently by kind: a controller
toast replaces the YAML toast, while an omitted controller sticker still
allows the YAML sticker.

`FAIL` emits no toast or sticker from attached feedback; the failure itself
shows one error toast (see [Scenario DSL: user-facing errors](scenario-dsl.md#63-user-facing-errors)).
Feedback returned from enter and exit hooks is not emitted; attach success
feedback to an action result. An exit hook that returns `fail()` vetoes the
transition and shows the `fail` message as an error toast; the engine does
not write `error.message` to context.

If the action navigates, feedback belongs to the first rendered destination
frame.

## Toast channels

| Channel | Engine output | Host responsibility |
|---------|---------------|---------------------|
| omitted or `inline` | Quote body segment | Render the quote with the screen; inline markup entities may be present |
| `bubble` | Bubble host effect | Create and later clear a separate feedback surface |
| `callback` | Callback host effect | Use the host's callback acknowledgement UI |

`type` (`INFO`, `SUCCESS`, `WARNING`, or `ERROR`) is semantic metadata. The
engine does not choose colors, icons, or host styling from it.

### Inline quote placement

Place a slot where the quote should appear:

```yaml
body:
  - row:
      - text: "Profile"
  - row:
      - toast: true
  - row:
      - field:
          source: profile.name
```

The slot emits nothing when no inline toast is active. If the step body has
no slot, the quote is placed ahead of the first body block and below the
header, so header text keeps its position when feedback appears. A slot is a
step-body item: one written in a `header` entry is rejected when the document
is loaded.

`ScreenView.compose(...)` exposes the result as `BodySegment.Quote`. Toast
copy uses the same inline markup as body `text` / `message`.
Adapters should preserve its distinction from plain and Markdown segments
when the host supports quotes.

### Bubble and callback

Bubble and callback toasts are `HostEffect` values. Apply them through
`HostEffects.apply(result, sink)`. They are not included in screen body
text.

A callback toast never carries a TTL: `Toast` clears it whenever the channel
is `CALLBACK`, so callback lifetime is controlled by the host API. Bubble TTL
is metadata passed to the sink.

## Sticker delivery

A sticker is always a host effect. It contains either:

- a host-defined pool key;
- an exact emoji source;
- an exact file resource path.

The engine does not choose from pools, verify file formats, load files,
upload media, cache host identifiers, or schedule deletion. Implement these
policies in `HostEffectSink.showSticker(...)`.

If one result contains both a bubble toast and a sticker, the sticker keeps
the separate overlay channel and the toast falls back to inline/default
rendering. This prevents two competing below-screen surfaces while retaining
both messages.

## TTL and persistence

Default metadata:

- toast TTL: 3 seconds;
- sticker TTL: 8 seconds;
- callback toast TTL: absent.

The engine never starts a timer. A host receiving bubble/sticker metadata
must schedule or otherwise implement clearing.

An ordinary toast is consumed after the result frame is rendered.
`persist: true` removes its TTL and keeps that toast on the same engine
object; only the toast survives, a sticker is always dropped after one
render. Render-only dispatches and rejected or blank input re-render the
persistent toast, because they leave the retained feedback in place. A
successfully applied text or choice input clears the active feedback, and a
typed action replaces it with whatever that action produces.

Persistent feedback is not stored in `ScenarioStore`: the persisted
`StackSnapshot` holds only the global context and the frames, so a new engine
object for the same `instanceId` starts with no feedback. Use persistent
context plus normal screen content for durable messages.

Use persistence primarily with inline feedback. A persistent bubble or
callback toast is emitted again as a host effect on each render-only
dispatch, so the sink must deduplicate if the host requires it.

A sticker cannot be persisted at all: `Sticker` has no `persist` flag, and
the asymmetry with `Toast` is intentional. A persistent sticker would repeat
its overlay effect on every later render of the same step, and the engine
has no effect for removing one. Keep a lasting message in the step body or
in a persistent inline toast.

## Adapter sequence

```java
EngineResult result = engine.dispatch(event);

HostEffects.apply(result, effectSink);

if (result instanceof EngineResult.Render render) {
    ScreenView screen = ScreenView.compose(
            render.model(),
            adapterContext.renderContext());
    host.paint(screen);
}
```

The result frame already contains inline quote content. `HostEffects`
delivers only callback, bubble, sticker, and inbound-dismiss operations.

## Limits

- Feedback is currently attached to invoke actions, not arbitrary text or
  choice input.
- It is ephemeral engine state, not a cross-user notification.
- One frame — header plus step body — can declare one inline toast slot.
- One result carries at most one toast and one sticker.
- Host APIs define visual styling, overlay placement, timer accuracy, and
  media support.

## Related guides

- [Scenario DSL reference](scenario-dsl.md)
- [Controllers](controllers.md)
- [Adapter kit](adapter-kit.md)
