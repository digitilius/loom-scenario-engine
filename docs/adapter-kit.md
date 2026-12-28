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

# Adapter kit

The adapter kit turns channel-neutral engine output into a screen and maps
host interactions back to typed engine events. Bot, webhook, HTTP, desktop,
and CLI integrations should use the push loop described here.

## Push loop

```text
host event
    → InputEvent
    → ScenarioEngine.dispatch
    → EngineResult
    → apply HostEffects
    → compose ScreenView
    → bind ScreenControl values
    → paint host UI
```

Initial render:

```java
EngineResult result = engine.dispatch(InputEvents.render());
```

Free text:

```java
EngineResult result = engine.dispatch(
        InputEvents.text(message.text(), message.id()));
```

Structured control:

```java
EngineResult result = engine.dispatch(InputEvents.from(control));
```

Opaque callback token:

```java
EngineResult result = engine.dispatch(
        InputEvents.fromToken(binding, instanceId, token));
```

Then handle the result:

```java
HostEffects.apply(result, effectSink);

if (result instanceof EngineResult.Render render) {
    ScreenView view = ScreenView.compose(
            render.model(),
            adapterContext.renderContext());
    List<List<BoundButton>> buttons =
            binding.bind(render.instanceId(), view.keyboard());
    host.paint(view, buttons);
} else {
    host.close();
}
```

Apply host effects before painting the result frame. `EngineResult.Done`
means the stack is empty and there is no screen to compose.

The blocking `ScenarioEngine.run(ScenarioRenderer)` API is useful for
scripts that own both input and output. It is not the integration template
for independently arriving bot or webhook events.

## Input events

| Event | Use |
|-------|-----|
| `InputEvents.render()` | Initial paint or safe re-render |
| `InputEvents.text(value, inboundRef)` | Free-form input; optional host message reference |
| `InputEvents.from(ScreenControl)` | Typed button or choice |
| `InputEvents.fromToken(...)` | Resolve an opaque host callback |

The engine never accepts a raw callback token. Missing bindings, null
controls, blank tokens, and unknown tokens map to a render event and leave
scenario state unchanged.

Build events through `InputEvents` rather than constructing `InputEvent`
records directly. A `CallbackInput` carrying a `null` action is rejected with
`IllegalArgumentException`: mapping a host payload to a `ScenarioAction` is
the adapter's job, and a silent re-render would hide the broken mapping.

`inboundRef` is returned as a dismiss host effect after text processing. Its
type and meaning belong entirely to the adapter.

## Interaction modes

`ScreenView.mode()` tells the host what input the current screen awaits:

| Mode | Host behavior |
|------|---------------|
| `INPUT` | Collect free text for text/number/date/time/date-time input |
| `CHOICE` | Render choice or boolean controls; action rows may also exist |
| `COMMAND` | Render action controls; no input target is awaiting a value |

Do not infer the mode from visible controls. A choice screen may include
both option rows and cancel/navigation actions.

## Screen view

`ScreenView` exposes:

| Field | Adapter responsibility |
|-------|------------------------|
| `body` | Render ordered `Plain`, `Rich`, `Markdown`, `Quote`, and `Pre` segments |
| `promptMessage` | Place the input prompt according to host conventions |
| `promptFormat` | Optional `TextStyle` list covering the whole prompt; cafe and CLI may ignore it |
| `emptyMessage` | Show when a choice provider has no options |
| `emptyFormat` | Optional `TextStyle` list covering the whole empty message; cafe and CLI may ignore it |
| `image` | Optional classpath bytes loaded by the kit |
| `poll` | Render a regular poll or quiz with a host-native API |
| `keyboard` | Convert typed buttons into host controls |
| `mode` | Select text, choice, or command interaction |
| `initialValue` | Optional prefill only; not submitted state |

`joinedPlain()` joins body segments with a single `\n` using only the text of
each segment, so markup entities are dropped and a `Markdown` segment
contributes its raw source verbatim. Null and empty segments are skipped, so
the result contains no blank separator lines. Rendered fields that are
already part of those body segments remain present; it does not separately
append prompt, empty-state copy, structured field metadata, or controls.
Hosts that distinguish Markdown, quotes, preformatted blocks, and inline
entities (`BodySegment.Rich` / quote entities) should iterate `body()`
instead of `joinedPlain()`. Map `TextStyle` to host formatting (Telegram
`MessageEntity` or HTML, CLI ANSI or strip).

The default compose method loads image and Markdown resources through the
thread context class loader. Use the overload accepting `ClasspathAssets`
when the host has a different resource-loading policy.

Poll and quiz answers are host-owned. The current engine event protocol has
no poll-answer event; map follow-up behavior explicitly in the adapter or
application.

## Screen controls

Every enabled keyboard button contains a typed `ScreenControl`:

- `ScreenControl.Action` wraps a parsed `ScenarioAction`.
- `ScreenControl.Choice` carries an input target and option value.

`InputEvents.from(...)` maps these to `CallbackInput` and `ChoiceInput`.
This keeps transport payload formats outside the engine.

`ScreenKeyboard` orders rows as:

1. choice options, one button per row, only in `CHOICE` mode;
2. one first/previous/next/last pagination row, only when the step declares
   pagination and the page has options;
3. YAML action rows, in declaration order, skipping empty rows.

Adapters should respect `ScreenButton.enabled()` and
`BoundButton.enabled()`. Disabled pagination controls are engine-safe no-ops,
but should still look disabled in the host UI. `ScreenButton.format` on a
pagination button is the active label's whole-string style, or
`inactiveLabel`'s style when the inactive text replaces a disabled label.
Choice rows and action rows carry an empty list. Cafe and CLI may ignore it,
the same way they ignore `promptFormat`.

## Opaque token binding

Hosts with short string callback payloads can use
`InMemoryControlBinding`:

```java
List<List<BoundButton>> bound =
        binding.bind(instanceId, view.keyboard());
```

Each bound button contains the label, opaque token, enabled flag, and
original control. Calling `bind` replaces every previous token for the same
`instanceId`; an old keyboard therefore becomes invalid after a new screen
is painted.

`bind` replaces the tokens of an instance but never removes the instance
itself, so a long-running host accumulates one entry per conversation it has
ever painted. Release it when the session ends:

```java
if (!(result instanceof EngineResult.Render)) {
    binding.unbind(instanceId);
    host.close();
}
```

`ControlBinding.unbind(String instanceId)` drops every token of that
instance, so a later `resolve` returns an empty result and the next callback
from a stale keyboard re-renders. Call it when a scenario reaches
`EngineResult.Done`, when the host closes the conversation, and whenever the
adapter evicts a cached engine. `unbind` is a `default` method that does
nothing, so a binding written before it exists still compiles; an
implementation holding per-instance state should override it, as
`InMemoryControlBinding` does. Passing `null` is ignored.

The in-memory binding is process-local. A distributed adapter must provide
a `ControlBinding` with matching lifetime and routing guarantees, or encode
and authenticate structured controls itself before calling
`InputEvents.from(...)`.

Never trust a host token as an action name or choice value without resolving
it through the binding. Unknown and expired tokens should re-render.

## Host effects

`EngineResult.Render.effects()` may contain:

| Effect | Host action |
|--------|-------------|
| dismiss inbound | Delete, hide, or acknowledge the host input reference |
| callback toast | Show short callback-scoped feedback |
| bubble toast | Show a separate feedback surface for the supplied TTL |
| sticker | Resolve and show the sticker for the supplied TTL |

Implement `HostEffectSink` and call `HostEffects.apply(...)`. The engine
does not schedule timers, delete host messages, resolve sticker pools, or
upload files. Those operations belong to the sink.

Inline feedback is already represented as a `BodySegment.Quote`, so it is
not repeated as a host effect. See [Feedback](feedback.md).

## Runtime identity

An adapter must assign a stable `instanceId` to one independent
conversation/session. The same id keys scenario persistence, callback
bindings, and an engine instance. Do not reuse an id across unrelated users
or channels.

Calls on one `ScenarioEngine` object are serialized. Separate engine objects
with the same id are not coordinated, so the application factory and store
must enforce the chosen concurrency model. See
[Configuration](configuration.md).

Both per-instance caches an adapter keeps — cached engines and control
bindings — are unbounded until the host bounds them. Evict them together: an
engine is safe to drop because the next one restores the stack from the
store, and the tokens of that instance are meaningless afterwards, so the
same place that evicts an engine should call `ControlBinding.unbind`. The
[quickstart factory](../examples/quickstart/README.md#engine-eviction) shows
the smallest version of this.

`EngineProvider` and `LruEngineProvider` generalize that pattern: the LRU
cache calls `ControlBinding.unbind` on eviction and `release`, and accepts an
optional host callback for adapter-local state (live messages, outboxes, and
similar). Examples delegate to `LruEngineProvider` instead of duplicating
LRU logic.

## Channel capabilities and degradation

`ChannelCapabilities` records per-channel limits (buttons per row, row and
button totals, label and callback payload lengths, text length) and feature
flags (quote, pre, edit-in-place, callback toast, timed bubble, dismiss
inbound, image, poll). Built-in constants `TELEGRAM`, `MAX`, and `CLI` match the production channels
used by the in-tree examples. See [examples/cafe](../examples/cafe/README.md)
for Max messenger integration and the Telegram Bot API for Telegram limits.

Adapters use the shared utilities below; the engine continues to emit the same
`ScreenView`, `BodySegment`, and `HostEffect` types for every channel.

| Utility | Role |
|---------|------|
| `KeyboardPacker` | Split wide rows, cap rows and buttons, truncate labels (UTF-16), validate callback token UTF-8 length on bound keyboards |
| `TextStyleDegradation` | Strip unsupported `TextStyle` entities; downgrade `Quote` / `Pre` to plain text |
| `FeedbackDegradation` | Plan native `HostEffectSink` delivery, inline quote merge, or drop per capability |

`FeedbackDegradation.FeedbackPlan` is a sealed result (`Native`, `InlineQuote`,
`Drop`) so adapters apply one mapping at the sink without changing engine
output.

## Related guides

- [Getting started](getting-started.md)
- [Scenario DSL reference](scenario-dsl.md)
- [Feedback](feedback.md)
- [Architecture](architecture.md)
- [API stability](api-stability.md)
