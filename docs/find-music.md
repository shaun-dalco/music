# Find Music

Find Music searches Jamendo and Audius for tracks that artists allow people to download for free.
It can preview them and save them to the device's `Music/Find Music` folder.

## Keys

Put keys in `local.properties` in the project's root. Git ignores that file. Gradle properties and
environment variables work too, for example on a build server.

| `local.properties` | Environment variable | Needed? |
| --- | --- | --- |
| `jamendo.clientId` | `JAMENDO_CLIENT_ID` | Yes, for Jamendo. Without it, only Audius is searched. |
| `audius.apiKey` | `AUDIUS_API_KEY` | No. It ties requests to your own Audius app. |
| `jamendo.downloadsEnabled` | `JAMENDO_DOWNLOADS_ENABLED` | No, `true` by default. |
| `audius.downloadsEnabled` | `AUDIUS_DOWNLOADS_ENABLED` | No, `true` by default. |

```properties
jamendo.clientId=your_client_id
audius.apiKey=your_api_key
```

- **Jamendo:** sign up at <https://devportal.jamendo.com>, create an application and copy its
  Client ID.
- **Audius:** create a key at <https://api.audius.co/plans>. Copy only the API key. The bearer
  token that comes with it must never go into an app.

Keys end up inside the APK, where anyone can read them.

With `downloadsEnabled=false`, a provider's tracks can still be found, previewed and opened on its
site, but not downloaded.

## Provider terms

Last checked on 2026-12-31.

Both providers let each artist choose whether a track can be downloaded, and both have an API for
fetching the file. Find Music shows a track only if that permission is explicitly given:

- Jamendo: `audiodownload_allowed` is true and there is a download link.
- Audius: `is_downloadable` is true, and the track isn't gated, unlisted or removed.

**The API terms are stricter than the APIs.** Get written permission from both providers before
you release the app, or switch their downloads off.

- [Jamendo's terms](https://devportal.jamendo.com/api_terms_of_use) say that applications must not
  offer "an offline access to the content". They also allow free use only for non-commercial apps,
  and adverts count as commercial. Contact: licensing@jamendo.com.
- [Audius's API terms](https://audius.co/documents/ApiTerms.pdf) allow only session-based caching
  of content. Contact: api@audius.co.

Jamendo also asks for credit to the artist and to Jamendo, and a link to each track's page. The
track list names both, and the page link is in each track's menu. Downloaded files carry the page
link and the licence in their comment tag.

## Adding a provider

1. Implement `MusicProvider` in `findmusic/data/provider`. `search` must return only tracks that
   the source explicitly offers as free downloads.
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
