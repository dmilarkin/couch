# Couch

An IPTV app for Google TV (built for a TCL set, works on any Android TV / Google TV device) with an Apple TV style interface and an iPhone companion that runs in Safari.

**What it does**

- Signs in with an Xtream Codes login (server, username, password). An M3U link of the usual `get.php?username=…&password=…` kind works too, because it contains the same login.
- Downloads your provider's whole catalog into a local database, so browsing and search are instant.
- Builds shelves on top of the provider's categories: language (read from tags like `EN |`, `FR -`, `[GR]`), decade, genre, top rated and recently added.
- **Library filter:** switch off whole languages (say, Greek) or individual provider categories. Hidden things disappear everywhere: home, browse, search and live TV.
- Merges duplicate copies of movies and series (4K, FHD, HD, other languages, and service tags like `NF`, `SC`, `AMZN` or `DSNP`) into one title with a version picker. Tags your provider puts in front of many titles are spotted automatically.
- **Plan to Watch:** a list for later, separate from My List. Movies leave it once you've watched them.
- **Discover** (needs a free TMDB key): about 80 live rows matched against your library, so everything in them is playable. Trending today and this week, popular right now, new releases, new episodes this week, best of the past year, hidden gems, top rated of all time, studios (A24, Neon, Ghibli, Pixar, Marvel, DreamWorks, Blumhouse, Focus, Searchlight), best of every genre, themes (heists, time travel, true stories, superheroes and more), decades, world cinema (British, French, Korean, Japanese, Spanish, Italian, Indian), and series rows like miniseries, K-dramas and anime. Christmas movies show up in November and December. With an OMDb key there's also a Rotten Tomatoes 90%+ row. The lists refresh on their own.
- **Critics and awards rows**: Rotten Tomatoes 90%+, critics' picks of the past year, Metacritic 81+, the IMDb 8+ club, Oscar winners, Emmy-winning series, "audiences loved it, critics didn't", and critics' favorites by genre (these need an OMDb key and fill in over a day or two as scores are looked up). Oscar Best Picture and Palme d'Or winners work without any key.
- **Phone shortcut on the TV**: a QR code sits in the top right of the main screens. Scan it with any phone camera to open the remote.
- **Library update progress**: the top bar shows the percentage while the library updates, and Settings and the phone show the details ("Saving movies · 12,000 of 31,245").
- **Updates from the TV**: Settings > Couch > Check for updates looks at your GitHub release and installs the new couch.apk (the TV asks you to confirm). The first time, Android asks you to allow Couch to install apps. The phone's Settings has the same button, and a dot appears on the TV's Settings tab when an update is ready.
- **Problem reports**: if Couch crashes, freezes, or Android closes it (for example out of memory during live TV), the next start says so and the phone's Settings > Problem report has the details, including what Couch was doing just before. Open it as text and share it from Safari. It never includes your login or stream addresses.
- - **Keys stay active**: Couch uses each API key when it opens (at most twice a day), so keys that lapse when unused, like OpenSubtitles, don't expire. The phone's Settings shows whether each key works.
- Remembers where you stopped in every movie and episode. Continue Watching, My List, and the next episode playing automatically. Titles count as watched at 90% (or with 3 minutes left), so end credits don't leave them stuck in Continue Watching. Remove anything from Continue Watching with a long press of OK on the TV, or the Remove link on the phone; it comes back if you watch it again.
- Series: season tabs and an episode strip.
- Player: playback speed (0.5x to 2x), quality (stream variants or the provider's versions), audio tracks, built-in subtitles, online subtitles from OpenSubtitles, zoom modes. Live TV has channel up/down and a now/next guide.
- Optional ratings and artwork from TMDB, plus IMDb and Rotten Tomatoes scores from OMDb.
- **Phone remote:** the TV shows a QR code and an address like `http://192.168.1.40:8642`. Scan the code, or type the address into any phone's browser on the same Wi-Fi, and a page served by the TV opens. From there you can sign in, set the library filter, browse, search, tap "Play on TV", and control playback (pause, seek, speed, subtitles, next episode). Your phone and TV just need to be on the same Wi-Fi. There's no App Store install and no Bluetooth.

---

## 1. Build the app (about 10 minutes, no coding)

You need a free GitHub account. GitHub builds the APK for you in the cloud.

1. Unzip `couch.zip`.
2. On github.com, create a new **public** repository (for example `couch`). Leave it empty.
3. Click **uploading an existing file** and drag in everything *inside* the unzipped `couch` folder. Commit.
   - On a Mac, Finder hides the `.github` folder. Press `Cmd + Shift + .` to show hidden files before dragging. If `.github/workflows/build.yml` still didn't upload, open **Add file → Create new file** on GitHub, type `.github/workflows/build.yml` as the name, paste the file's contents and commit.
4. Open the **Actions** tab. A build named "Build Couch APK" runs for about 5 minutes. When it shows a green check, the APK is published at:

   ```
   https://github.com/YOUR-NAME/YOUR-REPO/releases/download/latest/couch.apk
   ```

Prefer Android Studio? Open the `couch` folder, let Gradle sync, then use **Build → Build APK(s)**.

## 2. Install it on the TV (one time)

1. On the TV: **Settings → System → About**, then click **Android TV OS build** 7 times until it says you're a developer.
2. Install **Downloader** (by AFTVnews) from the Play Store.
3. Open Downloader and type the release link from step 1. Typing is easier with the Google TV app on your iPhone, which has a keyboard in its remote.
4. When asked, allow Downloader to install unknown apps (or turn it on under **Settings → Apps → Security & restrictions → Unknown sources**). Then tap **Install**.
5. Couch shows up under **Apps** on the home screen. You can move it to your favorites row.

**Updating later:** every push to the repo rebuilds the APK at the same link. Open Downloader, enter the same link and install over the old version. Your login, watch history and filters stay, because every build uses the same signing key (`app/couch-release.jks`).

If your repo is private, Downloader can't reach the link. Download `couch.apk` from the Actions run on your phone or computer instead, and send it with the "Send Files to TV" app.

## 3. First run

1. Open Couch on the TV. It shows a QR code.
2. Scan it with the iPhone camera and tap the link. Type your provider's server, username and password (or paste the M3U link) and tap **Connect**.
3. The TV downloads your library. Big providers take a minute or two.
4. Meanwhile the phone opens the **Library filter**. Untick the languages you never watch (or tap "Only English"), then go through the Movies, Series and Live tabs to hide whole categories. Tap **Save**.

Tip: in Safari, **Share → Add to Home Screen** turns the remote into an app icon.

## 4. Optional free extras

Add these keys in **Settings** on the phone. Each one is optional.

| What | Where to get it | What it adds |
|---|---|---|
| TMDB API key | themoviedb.org → Settings → API | Better backdrops, plots, TMDB ratings, cast |
| OMDb API key | omdbapi.com/apikey.aspx | IMDb, Rotten Tomatoes and Metacritic scores (needs TMDB too) |
| OpenSubtitles API key | opensubtitles.com → API consumers | Online subtitle search in the player |
| OpenSubtitles username and password | your opensubtitles.com account | More subtitle downloads per day |

This product uses the TMDB API but is not endorsed or certified by TMDB.

## Using it

**On the TV remote**

- Home: move across posters and the backdrop changes. OK opens a title. On Continue Watching, OK resumes right away and holding OK opens a menu (details, or remove it).
- Player: Back once shows a prompt, Back again goes Home. On a series or movie you opened from its page, the prompt also has a button back to the episodes or details.
- Long descriptions: move up to the plot on a movie or series page and press OK to read all of it.
- Movies and Series tabs: filter by category, language, decade and genre, and sort by date, rating or title.
- Live TV: categories on the left, channels in the middle, the guide on the right. Hold OK on a channel to add it to Favorites.
- Player, with the controls hidden: left/right skips 10 seconds (hold to go faster), OK pauses, up/down shows the controls. On live TV, up/down changes the channel.
- Player, with the controls showing: the bar has Audio, Subtitles, Speed, Quality, Version, Zoom and Next episode. Back hides the controls, and Back again leaves the player.

**Open Couch when the TV turns on:** in Couch's Settings, under Startup, switch on **Open Couch when the TV turns on**. The TV then asks for the "Display over other apps" permission: switch Couch on there and press Back. From then on Couch opens whenever the TV wakes from standby or restarts. A small helper keeps running in the background for this, which also keeps the phone remote reachable while you're in other apps. If your TV never shows the permission screen, look under **Settings → Apps → Special app access → Display over other apps**, or grant it once from a computer with `adb shell appops set app.couch.tv SYSTEM_ALERT_WINDOW allow`.

**On the phone:** Home, Browse, Search, Remote and Settings tabs. The Remote tab lists the subtitle tracks, so you can switch them off, back on, or to another language, or search online. "Play on TV" works whenever Couch is open on the TV. If the TV app is in the background, the title starts the moment you open Couch.

## Troubleshooting

- **The phone page won't load.** Make sure the phone and TV are on the same Wi-Fi. Guest networks often block devices from seeing each other. The address is shown in the TV's Settings.
- **"The provider refused the stream".** You may be at your connection limit (another device is watching). Some providers also only allow certain players, so try another **Player identity** in Settings.
- **Live channels stutter or won't start.** In Settings, switch off **Live TV as HLS** to use MPEG-TS instead.
- **A movie plays with no sound.** The TV can't decode that audio (usually DTS). Try another version. Or uncomment the `media3-ffmpeg-decoder` line in `app/build.gradle.kts`, using a version that matches Media3 from the Jellyfin releases page, and rebuild. That adds software decoding.
- **Movies are missing from a language shelf.** Languages come from the provider's naming. Anything without a tag shows as "No language tag" in the Library filter.
- **Couch closed by itself.** Open Settings in the phone remote and scroll to **Problem report**. Tap the box, copy everything and send it along. It shows exactly where it broke.
- **Live TV says "Reconnecting…".** The provider dropped the stream. Couch reconnects on its own a few times before showing an error.
- **Plain M3U playlists** (no username and password in the link) aren't supported. Nearly every provider offers the Xtream format.

## How it's built

- Kotlin, Jetpack Compose for TV (`androidx.tv:tv-material`), Media3 ExoPlayer with HLS and OkHttp, Room for the catalog, Coil for images.
- `data/` has the Xtream client (streaming JSON parser for huge catalogs), the title parser (language, year, quality, genre), the Room database, catalog sync, TMDB/OMDb and OpenSubtitles.
- `remote/` has the small web server on the TV (NanoHTTPD, port 8642) that serves `assets/web/index.html` to your phone. By default any phone on your Wi-Fi can use it. Turn on **Phones need the QR code** in the TV's Settings to allow only phones that scanned the code (it carries a pairing token).
- `ui/` has the screens.

The signing key is committed so updates install over each other. That's fine for a personal sideloaded app. Don't reuse it for anything published.
