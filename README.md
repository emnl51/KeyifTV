# Keyif TV

![Platform](https://img.shields.io/badge/Platform-Android%20TV-3DDC84?style=flat-square&logo=android&logoColor=white)
![Language](https://img.shields.io/badge/Kotlin-2.1.0-7F52FF?style=flat-square&logo=kotlin&logoColor=white)
![UI](https://img.shields.io/badge/Jetpack%20Compose-TV%20Material%203-4285F4?style=flat-square&logo=jetpackcompose&logoColor=white)
![Database](https://img.shields.io/badge/Persistence-Room%20%2B%20DataStore-00758F?style=flat-square)
![AI](https://img.shields.io/badge/AI-Firebase%20AI%20Logic-FFCA28?style=flat-square&logo=firebase&logoColor=black)
![SDK](https://img.shields.io/badge/SDK-Min%2026%20%7C%20Target%2035-555555?style=flat-square)

**Keyif TV** is a native Android TV movie and series discovery, taste-profiling, and playback application built with Kotlin and Jetpack Compose. It pairs live TMDB catalogs and two-way TMDB account synchronization with an on-device taste engine, Rotten Tomatoes critic/audience score enrichment, Gemini-powered AI insights via Firebase AI Logic, and a multi-source WebView embed player.

> **Note**: While the project documentation is in English, the in-app interface is localized in Turkish (`Ana Sayfa`, `Keşfet`, `Ara`, `Kütüphanem`, `İzlediklerim`, `Künye Profilim`, `Ayarlar`).

---

## Features & Screens

| Screen | Purpose & Capabilities |
| --- | --- |
| **Home** (`Ana Sayfa`) | Live TMDB rails (Trending Day/Week, Popular, On Air / Now Playing, Top Rated, Upcoming), Resume Watching progress row, and personalized recommendation rails. |
| **Discover** (`Keşfet`) | Multi-faceted discovery grid ranked by personal taste match, popularity, TMDB score, or release date, with filters for genre, cast/crew people (`AND`/`OR`), era, minimum rating/votes, language, and unwatched status. |
| **Search** (`Ara`) | Real-time TMDB search across movies, TV series, and people, backed by local Room query caching. |
| **Library** (`Kütüphanem`) | Personal watchlist and saved titles synced locally and with your connected TMDB account. |
| **Watched** (`İzlediklerim`) | Watch history, user ratings, and episode-level playback progress for continuing TV series. |
| **Calendar** (`Takvim`) | Upcoming and recently aired episodes and movie release tracking grouped into Today, Upcoming, and Recent buckets. |
| **Cinephile Profile** (`Künye Profilim`) | Taste DNA analytics showing top directors, writers, actors, genre/decade/language distributions, favorite people, and an AI-generated **Sinefil DNA** persona. |
| **Media Detail** | Full overview, cast & crew credits, TV seasons/episodes, official YouTube trailers, Rotten Tomatoes Tomatometer/Audience scores & consensus, and an AI review summary. |
| **Person Detail** | Biography, birth details, filmography sorted by role/work, favorite toggle, and one-click filtering in Discover. |
| **WebView Player** | Full-screen embedded player supporting 16 built-in streaming sources plus official YouTube trailer playback, top-right server/episode/trailer switchers, and progress saving. |
| **Settings** (`Ayarlar`) | Five configuration tabs: **Account** (TMDB v3 login & two-way sync), **API** (custom TMDB key override), **Recommendation** (presets & weight tuning), **Filters** (era, minimum score/votes, anime & hidden genres), and **Cache** (Room & 512 MB Coil image cache stats/cleanup). |

---

## Recommendation Engine & Intelligence

Keyif TV models user preferences locally without requiring an external recommendation backend:

1. **Taste Profiling (`TasteProfiler`)**: Aggregates watched titles, 1–10 ratings, watchlist signals, episode progress, and favorite people into weighted affinities for directors, writers/creators, actors, genres, decades, and languages, while tracking penalized genres/people from low ratings or dismissals.
2. **Candidate Scoring (`CandidateScorer`)**: Computes personalized affinity percentages, matched credit reasons (e.g., matching director/writer/actor), and serendipity picks.
3. **Discover Ranking (`DiscoverRanker`)**: Applies user-configured weights, `DiscoveryMode` (`FOCUSED`, `BALANCED`, `ADVENTUROUS`), and presets (`BALANCED`, `AUTEUR`, `HIDDEN_GEMS`, `ACCLAIMED`).
4. **AI Features (`CinandroAiClient`)**:
   - **AI Review Summaries**: Streams structured JSON evaluations (overall summary, sentiment label, pros, cons, audience fit) from TMDB metadata and reviews.
   - **Cinephile DNA Persona**: Generates an archetype title, summary, signature viewing style, strengths, and blind spots from your taste profile.
   - **Model Failover**: Uses `gemini-4-hydrogen` (`ThinkingLevel.LOW`, 25s timeout) with automatic failover to `gemini-3.5-flash-lite` (`ThinkingLevel.MINIMAL`, 35s timeout) on transient errors or timeouts.

---

## Architecture & Tech Stack

### System Architecture

```
┌─────────────────────────────────────────────────────────────────────────┐
│                       Keyif TV (Android TV / Compose)                   │
├───────────────────────────┬─────────────────────────────────────────────┤
│    UI & Navigation Shell  │           Domain & Intelligence             │
│  TV Navigation Drawer     │  TasteProfiler & CandidateScorer            │
│  Home / Discover / Search │  DiscoverRanker (Presets & Filters)         │
│  Library / Watched / DNA  │  EmbedPlayerCatalog (16 WebView Sources)    │
│  Detail & WebView Player  │  Core Media, Calendar & Cache Models        │
├───────────────────────────┴──────────────────┬──────────────────────────┤
│              Local Persistence               │     Remote Services      │
│  Room Database (Offline & TTL Cache)         │  TMDB v3 API & Sync      │
│  DataStore (Preferences & TMDB Session)      │  Rotten Tomatoes Parser  │
│  Coil Disk Cache (512 MB Artwork Cache)      │  Firebase AI Logic +     │
│                                              │  App Check (Gemini)      │
└──────────────────────────────────────────────┴──────────────────────────┘
```

`CinandroRepository` coordinates local Room tables, DataStore preferences, Ktor network clients, and `CinandroAiClient` into a unified `CinandroEngineSnapshot` state flow observed by the Jetpack Compose TV UI.

### Tech Stack

| Layer | Technology |
| --- | --- |
| **Language & Build** | Kotlin `2.1.0`, Gradle `9.3.1` (Kotlin DSL), AGP `8.7.3`, KSP `2.1.0-1.0.29`, JDK 17 target |
| **UI & TV Navigation** | Jetpack Compose (BOM `2025.01.00`), Material 3, Android TV Material 3 (`1.0.1`), Navigation Compose (`2.8.5`), Material Icons Extended |
| **Persistence & Caching** | Room (`2.6.1`, database v9 with WAL mode & TTL response cache), Preferences DataStore (`1.1.2`), Coil 3 (`3.0.4` with 512 MB disk cache) |
| **Networking & Serialization** | Ktor Client (`3.0.3`, OkHttp engine + ContentNegotiation), `kotlinx.serialization` (`1.7.3`), `kotlinx.coroutines` (`1.9.0`) |
| **AI & Security** | Firebase BoM (`35.2.0`), Firebase AI Logic (`firebase-ai`), Firebase App Check (`debug` & `recaptcha`), Google Services (`4.6.0`), Secrets Gradle Plugin (`2.0.1`) |
| **Testing** | JUnit 4 (`4.13.2`), `kotlinx-coroutines-test` |

---

## Prerequisites & Setup

### Requirements
- **Android Studio** (Ladybug or newer) or **Gradle 9.3.1** with **JDK 17+**
- **Android SDK** with `compileSdk = 35` and `minSdk = 26`
- An Android TV device/emulator or standard Android landscape emulator (touchscreen and leanback are both supported as non-required hardware features)

### 1. TMDB API Key Configuration
Keyif TV uses the **Secrets Gradle Plugin** to inject `TMDB_API_KEY` into `BuildConfig.TMDB_API_KEY`:

1. Create a `.env` file in the project root (or configure `TMDB_API_KEY` in your environment / AI Studio Secrets panel) based on `.env.example`:
   ```properties
   TMDB_API_KEY=your_actual_tmdb_v3_api_key
   ```
2. Placeholder values matching `your_*_here` are automatically ignored at runtime by `ProjectApiConfig.sanitizeSecret`.
3. Alternatively, you can enter or override your TMDB v3 API key directly inside the app under **Settings > API** (`Ayarlar > API`), and optionally sign in with your TMDB account under **Settings > Account** for two-way watchlist, watched, and rating sync.

### 2. Firebase AI Logic & App Check Setup
AI Review Summaries and Cinephile DNA use **Firebase AI Logic** (`Firebase.ai`) authenticated via **Firebase App Check**—no `GEMINI_API_KEY` is required.

- Ensure `app/google-services.json` is present for application ID `com.cinandro.tv`.
- `MainActivity.onCreate()` calls `configureAppCheck(this, intent)` before Compose initialization:
  - **Debug builds**: Uses `DebugAppCheckProviderFactory` (accepts `FIREBASE_APPCHECK_DEBUG_TOKEN` via launch intent extra and persists synchronously).
  - **Release builds**: Uses `RecaptchaAppCheckProviderFactory` reading `recaptcha_site_key` from `app/src/main/res/values/firebase_applet_config.xml`.

---

## Building & Testing

### Build Debug APK
```bash
gradle assembleDebug
```
The debug APK is generated at `app/build/outputs/apk/debug/app-debug.apk` and signed with `debug.keystore`.

### Run Unit Tests
```bash
gradle :app:testDebugUnitTest
```

### Unit Test Suites

| Test Suite | Coverage |
| --- | --- |
| `CinandroCacheTest` | 512 MB image cache quota invariants, `kotlinx.serialization` round-trips for cached TMDB payloads, TTL cache entities, and in-flight request coalescing. |
| `CalendarAndResumeTest` | Upcoming vs. aired TV episode target resolution and Turkish watch-time label formatting. |
| `GenreCatalogTest` | Turkish TMDB genre catalog lookups, Turkish locale collator sorting, and remote genre merging. |
| `EmbedPlayerCatalogTest` | 16-source embed player generation for movies and TV episodes, plus YouTube trailer embed URLs. |
| `CandidateScorerTest` | Director/writer/actor affinity scoring, negative penalty application, and serendipity picks. |
| `DiscoverRankerTest` | Discover threshold filtering, fallback peak reporting, and `DiscoverSortOption` ordering. |
| `TasteProfilerTest` | Cold-start detection, user interaction profiling, role influence breakdown, and penalized genre/person exclusion. |

---

## Project Structure

- `app/` — Single-module Android TV application containing UI screens, TV navigation shell, WebView player, Room database & DataStore preferences, TMDB/Rotten Tomatoes/Gemini remote clients, domain models, recommendation engine, and unit tests.
- `gradle/` — Gradle wrapper (`9.3.1`) and centralized dependency version catalog (`libs.versions.toml`).
- `.env.example` — Template for `TMDB_API_KEY` injected via the Secrets Gradle Plugin.
