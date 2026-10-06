# Links category in "Media and files" — design + progress

Goal: in a room, chat settings → **Media and files**, add a **Links** category alongside
Images / Files, listing links sent in the chat (WhatsApp-style).

## The blocking discovery (why this is not a small change)

The gallery's timeline is created with `CreateTimelineParams.MediaOnly`, which
`JoinedRustRoom.createTimeline` maps to the SDK filter:

```kotlin
TimelineFilter.OnlyMessage(types = listOf(FILE, IMAGE, VIDEO, AUDIO, GALLERY))
```

So the media timeline **never contains text messages** — and a link lives in a text message.
`EventItemFactory.create` also returns `emptyList()` for `TextMessageType` / `NoticeMessageType` /
`EmoteMessageType` (logged as "Should not happen"). Therefore links appear nowhere in the gallery
today: not in Images, not in Files.

`RoomMessageEventMessageType.TEXT` (and `NOTICE`) exist in the SDK enum
(`org.matrix.rustcomponents.sdk`, AAR 26.09.28), so the filter can be widened.

## Plan (dependency order)

1. `CreateTimelineParams` — add `LinkableMessages` (name TBD) and map it in `JoinedRustRoom` to
   `TimelineFilter.OnlyMessage(listOf(TEXT, NOTICE))` with its own focus + `internalIdPrefix`.
   **A separate timeline, not a widened `MediaOnly`**, so the Images/Files tabs keep their current
   cost and only the Links tab pays for scanning text.
2. `MediaItem` — new `Link` variant (url, eventId, sender, dateSent, dateSentFull).
3. `EventItemFactory` — for `TextMessageType` / `NoticeMessageType`, extract URLs from
   `body` (and `formatted.body` for anchor hrefs) and emit `MediaItem.Link` per unique url.
4. `GroupedMediaItems` + `MediaItemsPostProcessor` — a third bucket `linkItems`; keep date separators
   per bucket as the existing two do.
5. `MediaGalleryMode` — add `Links`. The segmented row already iterates `MediaGalleryMode.entries`,
   so it picks this up.
6. `MediaGalleryDataSource` — supply link items from the new timeline (lazily: do not open the text
   timeline until the Links tab is opened).
7. `MediaGalleryPresenter` — merge the new flow, `LoadMore` for it, and Share / Copy / Open actions.
8. `MediaGalleryView` — link rows (url, sender, date), empty state, pagination.
9. Tests + previews + `temporary.xml` strings.

## Constraints / gotchas

- URL extraction must be app-side; `LinkifyHelper` is span/`URLSpan` based (`android.text`), not a
  `List<String>` extractor, so it is not directly reusable — either add a small extractor or run it
  and read spans back.
- Never edit `localazy.xml`; new strings go in the module's `temporary.xml`.
- Logging is Timber only.
- The Rust SDK is a **prebuilt AAR** — no Rust changes are possible, only Kotlin-side filter wiring.
- `FocusedMediaTimeline` cache and `GroupedMediaItems.hasEvent` assume two buckets; both need
  updating if they are to stay correct.
