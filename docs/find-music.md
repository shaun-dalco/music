# Find Music

Find Music searches Jamendo and Audius for tracks that artists allow people to download for free.
It can preview them and save them to the device's `Music/Find Music` folder.

It also finds music on YouTube. Those results carry YouTube's icon and open in YouTube Music. They
can't be previewed or downloaded in this app: YouTube's terms forbid downloads, and playing sound
without the video.

## Keys

Put keys in `local.properties` in the project's root. Git ignores that file. Gradle properties and
environment variables work too, for example on a build server.

| `local.properties` | Environment variable | Needed? |
| --- | --- | --- |
| `jamendo.clientId` | `JAMENDO_CLIENT_ID` | Yes, for Jamendo. Without it, only Audius is searched. |
| `audius.apiKey` | `AUDIUS_API_KEY` | No. It ties requests to your own Audius app. |
| `youtube.apiKey` | `YOUTUBE_API_KEY` | Yes, for YouTube Music. Without it, YouTube isn't searched. |
| `jamendo.downloadsEnabled` | `JAMENDO_DOWNLOADS_ENABLED` | No, `true` by default. |
| `audius.downloadsEnabled` | `AUDIUS_DOWNLOADS_ENABLED` | No, `true` by default. |

```properties
jamendo.clientId=your_client_id
audius.apiKey=your_api_key
youtube.apiKey=your_api_key
```

- **Jamendo:** sign up at <https://devportal.jamendo.com>, create an application and copy its
  Client ID.
- **Audius:** create a key at <https://api.audius.co/plans>. Copy only the API key. The bearer
  token that comes with it must never go into an app.
- **YouTube Music:** see below.

Keys end up inside the APK, where anyone can read them.

With `downloadsEnabled=false`, a provider's tracks can still be found, previewed and opened on its
site, but not downloaded.

### YouTube API key

1. In the [Google Cloud console](https://console.cloud.google.com/), create a project just for this
   app. YouTube's policies ask for one project per app.
2. Enable [YouTube Data API v3](https://console.cloud.google.com/apis/library/youtube.googleapis.com).
3. Under **APIs & Services > Credentials**, create an API key.
4. Restrict the key to YouTube Data API v3, and to Android apps with this app's application ID and
   the SHA-1 of the certificate that signs the APK. The app sends both with each request.
   `./gradlew signingReport` prints the SHA-1.

The free limit is 100 searches a day, shared by everyone who uses the key. Each new search and each
"Load more" uses one. Repeating a search while the app is open doesn't. Google resets the limit at
midnight Pacific time, and you can
[ask for more](https://support.google.com/youtube/contact/yt_api_form).

## Provider terms

Last checked on 2026-12-31.

Jamendo and Audius let each artist choose whether a track can be downloaded, and both have an API for
fetching the file. Find Music offers a download only if that permission is explicitly given:

- Jamendo: `audiodownload_allowed` is true and there is a download link.
- Audius: `is_downloadable` is true, and the track isn't gated, unlisted or removed.

**The API terms are stricter than the APIs.** Get written permission from Jamendo and Audius before
you release the app, or switch their downloads off.

- [Jamendo's terms](https://devportal.jamendo.com/api_terms_of_use) say that applications must not
  offer "an offline access to the content". They also allow free use only for non-commercial apps,
  and adverts count as commercial. Contact: licensing@jamendo.com.
- [Audius's API terms](https://audius.co/documents/ApiTerms.pdf) allow only session-based caching
  of content. Contact: api@audius.co.

Jamendo also asks for credit to the artist and to Jamendo, and a link to each track's page. The
track list names both, and each track's menu can open or copy the page link. Downloaded files carry the page
link and the licence in their comment tag.

### YouTube

YouTube Music has no public API, so results come from the music category of the
[YouTube Data API](https://developers.google.com/youtube/v3/docs/search/list). The
[developer policies](https://developers.google.com/youtube/terms/developer-policies) decide how
they are shown:

- No downloads, no offline playback, and no sound without the video. So results only link out.
- Results must not be changed or filtered. The title, artist, album and genre choices therefore make
  no difference to them.
- They may appear next to other sources if it's clear which are from YouTube, so each has the icon.
- The app must link to YouTube's terms and Google's privacy policy. The search screen does.
- **Before you release the app,** it needs its own privacy policy that users agree to. It doesn't
  have one yet.
- Never commit the key. The policies forbid putting it in an open source project.

## Adding a provider

1. Implement `MusicProvider` in `findmusic/data/provider`. Set `downloadUrl` only for
   tracks that the source explicitly offers as free downloads. Without a `previewUrl`, tapping a
   track opens its page.
2. Add it to the list in `findmusic/di/FindMusicModule.kt`.

Searching, merging, previews and downloads then work without other changes.

## How downloads work

- WorkManager runs each download, up to three at a time. They continue when the app is closed, and
  wait for a connection.
- Network failures and busy servers are retried up to four times, with growing delays.
- `AudioTagger` embeds the track's details and cover art. If a file can't be tagged, it's saved
  without tags.
- `MusicStore` saves the file through MediaStore, so other music players see it too.
- A track isn't downloaded again while its file exists. The same title, artist and length, within
  three seconds, counts as the same song, even from another provider or already in the library.
