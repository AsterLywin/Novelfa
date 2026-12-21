<p align="center">
  <img src="android/core/common/src/main/res/drawable-nodpi/app_logo.png" width="140" alt="Novelfa Logo"/>
</p>

<h1 align="center">Novelfa | ناول‌فا</h1>

<p align="center">
  <b>A complete book &amp; story file reader for Android — novels, manga and comics in any language: EPUB, PDF, CBZ/CBR/CB7/CBT, MOBI/AZW3, TXT, Markdown, DOCX, FB2 and RTF</b><br/>
  <i>کتاب‌خوان کامل اندروید برای هر فایل کتاب و داستان، در هر زبانی — با پشتیبانی کامل راست‌به‌چپ و چپ‌به‌راست.</i><br/>
  🇮🇷 <a href="README.md">فارسی</a>
</p>

<p align="center">
  <img src="https://img.shields.io/badge/Platform-Android-3DDC84?logo=android&logoColor=white" alt="Platform"/>
  <img src="https://img.shields.io/badge/Android-Kotlin%202.0.20%20%7C%20Jetpack%20Compose-7F52FF?logo=kotlin&logoColor=white" alt="Android stack"/>
  <img src="https://img.shields.io/badge/Android-Min%20SDK%2029%20%7C%20Target%2035-3DDC84?logo=android&logoColor=white" alt="Android SDK"/>
  <img src="https://img.shields.io/badge/Version-2.0.0.0-4C8DFF" alt="Version"/>
  <img src="https://img.shields.io/badge/Status-Released-2EA043" alt="Status"/>
  <img src="https://img.shields.io/badge/UI-FA%20%7C%20EN-2EA043" alt="UI languages"/>
  <img src="https://img.shields.io/badge/License-GPL--3.0-4C8DFF" alt="License"/>
</p>

<p align="center">
  <a href="#features">✨ Features</a> ·
  <a href="#xp">⭐ XP & Ranks</a> ·
  <a href="#backup">💾 Backup</a> ·
  <a href="#structure">🗂️ Project Structure</a> ·
  <a href="#build">🚀 Build & Run</a> ·
  <a href="#credits">🙏 Credits</a>
</p>

---

<a id="about"></a>

## 📖 About

**Novelfa** is a **complete book reader** for Android — a home for all your book and story files: novels and web novels, e-books, manga, manhwa and comics, documents and text files, in **any language** — Persian and Arabic with full RTL layout, English and other LTR languages, even CJK text. Each book's direction and layout are detected automatically from its language, and the UI is Persian/English. Around that core sits a personal library: day/night character themes, collections, an XP rank system, highlights and notes, a private lock, and a portable backup — all for comfortable, enjoyable reading in any language and any format.

This repository holds the **Android version** of Novelfa, developed by **[AsterLywin](https://github.com/AsterLywin)**. The project is based on **[NovelFaReader](https://github.com/ali1234536/NovelFaReader)**, the original Windows WPF app by **[ali1234536](https://github.com/ali1234536)**; the Windows app itself is not in this repository — it lives upstream with Ali.

### 🔎 At a glance

| | |
|---|---|
| 📚 **Book formats** | EPUB · PDF · CBZ/ZIP · CBR/RAR · CB7/7Z · CBT/TAR · MOBI/AZW3 · TXT · Markdown · DOCX · FB2/FBZ · RTF |
| 🌍 **Book languages** | Any language — RTL (Persian, Arabic…) and LTR (English…) with automatic direction detection |
| 🖼️ **Native viewer** | PDF and comics with the PDFium engine and native rendering, no EPUB conversion |
| 📱 **Platform** | Android (Kotlin + Jetpack Compose) |
| 🌐 **UI languages** | Persian (RTL) · English (LTR) |
| 💾 **Backup file** | ‎`.novelfabak` — portable between devices |
| ⭐ **Progression** | XP, 15 rank titles (75 steps to 50,000 XP), quests, achievements and prestige |
| ✅ **Status** | Official release 2.0.0.0 — [Download APK](https://github.com/AsterLywin/Novelfa/releases/tag/v2.0.0.0) |

### 📥 Download

Most 1.0.0.1 bugs and lags are fixed in this release, from book-open crashes, delete and zoom issues to reader and library slowdowns.

Get 2.0.0.0 from the [Releases page](https://github.com/AsterLywin/Novelfa/releases/tag/v2.0.0.0) (Android 9+, arm64 and armeabi-v7a).

### Contents

- [✨ Features](#features)
- [⭐ XP & Rank System](#xp)
- [💾 Backup & Restore](#backup)
- [🗂️ Project Structure](#structure)
- [🛠️ Tech Stack](#tech)
- [🚀 Build & Run](#build)
- [🙏 Credits](#credits)

---

<a id="features"></a>

## ✨ Features

### 📚 Reading

- Full EPUB rendering with automatic direction and layout from the book's own language (RTL / LTR)
- TXT, Markdown, DOCX, FB2/FBZ and RTF books are read too, converted into the same text-reading flow; formats are also detected from file content, not just the extension
- In-book search with Persian/Arabic normalization (ی/ي, ک/ك, diacritics, ZWNJ, digits) and search history, five-color highlights and notes on the text
- Footnotes two ways: jump to the note or a floating popup, without losing your place
- Selection menu: copy, quote, translate and quote card; quotes are saved per book and export to Markdown or plain text
- **Dialogue cards:** turn any sentence or dialogue into a styled image card with speaker and book name, a chosen marker and several styles, ready to save and share
- Sentence-precise bookmarks and a bookmarks/highlights list that jumps straight to the point
- Whole-book page numbers next to "section X of N", and digits matched to the UI language (Persian/Latin) in every viewer
- Two reading modes: **vertical** (continuous scroll or single-section) and **horizontal paged** (page-by-page)
- Images sized to the page in paged mode — no blank pages, no cropped images
- Per-book settings: font, text size (A+/A− buttons and numeric box, with a notice at the 10–72 limits), line spacing and margins
- 6 light/dark reading themes + a reading theme that follows the active character theme
- Resume exactly at the last position, with a per-chapter progress bar
- Chapter list with a number chip per chapter and the current chapter highlighted
- Page-turn by finger drag and by tap (outer quarters turn, middle half is inert, links never turn) with automatic pagination recovery on failure
- **Native page viewer for PDF and comics (CBZ/ZIP, CBR/RAR, CB7/7Z and CBT/TAR):** native PDFium rendering — scanned pages as images, PDF outline, a PDF password asked in the viewer itself (session-only, never stored), and ZIP passwords opened there too; nested archives (chapter inside chapter) open as well
- Native viewer modes: paged, vertical and horizontal strips, dual-page with solo cover; finger zoom applies to all pages (not just the current one), animated double-tap zoom, manual margin crop, filters (grey/contrast/invert), a night mode that works on beige-paper scans, and page rotation
- Reader bars auto-hide after 5 seconds and return on tap; PDF settings are separate from comics, with PDF text selection and page crop/save, and exact reading-position restore
- Image-book reader: per-series profiles, drawer, thumbnails, history, live tap-zone preview, auto-scroll, page counter, zoom percentage, keep-screen-on, orientation lock, page gap and end-of-section card
- AVIF comics use a native decoder; prebuilt libraries ship in the repo, so no NDK is needed to build

### 🗂️ Library & Collections

- Search, sorting, and tabs for all books / reading / finished / favorites / recently opened
- Single and batch import of every format, with an overwrite-confirmation dialog for duplicates
- **Series-folder import:** pick one folder and every book inside it (subfolders included) is registered in place, with no copying — picking the same folder again adds only the new chapters
- A Storage section in Settings: cache size by kind, cleared with one tap
- Open a file directly from Android's file manager with automatic import; optional in-place reading (off by default) opens a book without copying it and never touches the original file
- Library format filter (EPUB, PDF, Comic, Markdown, TXT, DOCX)
- Multi-select with select-all and batch delete with Undo
- Personal collections: create, rename, pin, per-collection stats, and "continue reading" inside each collection
- A "continue reading" card and live library stats on the home screen
- Book pinning, five-state reading status, document-ZIP bundles as one item, continue-reading widget, reading stats with week/month charts, avatar crop and new icons
- A 5-page first-run guide (welcome, adding books, reading modes, XP ranks, backup & themes), re-openable from the About dialog

### 🎨 Themes & Personalization

- 47 day/night character themes in accordion, alphabetical categories (Re:Zero, Shadow Slave, Monogatari, Other — Subaru, Ram, Rem, Beatrice, Otto Suwen, Emilia, Julius Juukulius, GTA 6, Echidna, …), each with its own palette
- Emblem watermark, background aura glow, and themed animated particles — butterflies, petals, snow, and more (the app warns you if you enable particles while no theme is active)
- The "Tsugi" theme: decorative stitching on cards and covers, and a tear effect beside the book being read
- A bite effect on the covers of finished books
- Secret themes unlockable with codes — `BEAKO` · `EMT` · `TEA` · `ANA` · `NADE` — plus themes unlocked by rank
- 47 character themes are spread over 75 rank steps up to 50,000 XP; unlocked themes never re-lock
- Accent color with ready presets and a free HSV picker
- Built-in Persian fonts (Vazirmatn, Koodak, …) + adding your own font with preview and search + tap-to-select from a list
- UI language and direction independent of the book: Persian (RTL) or English (LTR)

### 🔐 Privacy

- PIN lock for entering the app and for private books — secure PBKDF2 hashing and temporary lockout after repeated failed attempts; the lockout clock is the device's elapsed time, so moving the system clock forward cannot end a lockout early

---

<a id="xp"></a>

## ⭐ XP & Rank System

> Current system: 15 titles × 5 stars = 75 steps, 50,000 XP cap, daily/weekly quests, achievements, and prestige beyond the cap.

Reading progress is measured in **XP**, not just finished books.

**How do you earn XP?**

- The XP unit is **one book section** (spine item): `max(1, (words + 1000) / 2000)` — in CJK text, each character counts as one word.
- A section's XP is recorded only when you actually visited it, stayed at least 5 seconds, and left it; each section pays out once.
- The book-completion bonus — `max(10, bookXp / 10)` — is paid only when the last section is credited and at least 90% of sections are credited; each book pays it once. Sections under 50 words (cover, table of contents, copyright, one-line pages) are exempt from both sides of the 90% — they still earn their own unit XP, but skipping them can no longer block the bonus.
- Private-shelf books earn no XP.

**15 titles, 5 stars each**

Daily and weekly quests and 10 achievements (3 hidden) grant extra XP; the profile frame and rank emblem evolve with every star and ascension, and theme-unlock/rank-up celebrations were redesigned.

Stars are drawn fractionally and fill continuously with progress inside a title. Tapping the rank badge on the home screen opens the "View all ranks" dialog with every title, its progress, and its locks; the Settings progress card shows the current level, total XP, and the nearest locked theme.

| # | Title | عنوان | Min XP |
|:---:|---|---|---:|
| 1 | Newcomer | تازه‌وارد | 0 |
| 2 | Library Passerby | رهگذر کتابخانه | 50 |
| 3 | Book Lover | کتاب‌باز | 150 |
| 4 | Bookworm | کتاب‌خور | 400 |
| 5 | Story Hunter | شکارچی داستان | 1000 |
| 6 | Librarian | کتابدار | 2000 |
| 7 | Lost in Worlds | غرق‌شده در دنیاها | 3500 |
| 8 | Keeper of the Forbidden Library | نگهبان کتابخانه‌ی ممنوعه | 5750 |
| 9 | Library Legend | افسانه‌ی کتابخانه | 9000 |
| 10 | Sage of Pleiades | دانای پلایادس | 13000 |
| 11 | Monster of Pleiades | هیولای پلایادس | 17500 |
| 12 | Devourer of Worlds | بلعنده‌ی جهان‌ها | 23000 |
| 13 | God of the Library | خدای کتابخانه | 29000 |
| 14 | Keeper of Eternity | نگهبان ابدیت | 35000 |
| 15 | Beyond the Story | فراتر از داستان | 40000 |

**Eternity marks:** past the 50,000 XP cap (prestige), every 10,000 XP earns one eternity mark:

| # | Mark | نشانه |
|:---:|---|---|
| 1 | Ember of Eternity | اخگر ابدیت |
| 2 | Stardew | شبنم ستاره‌ای |
| 3 | Golden Leaf | برگ زرین |
| 4 | Silver Crescent | هلال نقره‌ای |
| 5 | Paper Sun | خورشید کاغذی |
| 6 | Galactic Crown | تاج کهکشانی |
| 7 | Keeper’s Wing | بالِ نگهبان کتاب |
| 8 | Heart of Pleiades | قلب پلایادس |
| 9 | Throne of Eternity | تخت ابدیت |
| 10 | Eternal Sun of Worlds | خورشید ابدیتِ جهان‌ها |

**Celebrations** appear only on the home screen (never mid-reading) and survive app restarts.

**Migration from the legacy rank:** if you ranked under the old finished-books system, your XP is built from the max of three values — the library estimate, the legacy-rank floor, and stored XP — and your rank never goes down. Floors: 0→0, 1→100, 2→300, 3→1500, 4→8000, 5→12000, 6→18000.

---

<a id="backup"></a>

## 💾 Backup & Restore — ‎`.novelfabak`

Your profile is packed into one portable file, so a fresh device — or a reinstall — restores everything to its place.

**What's inside a backup?**

User fonts, avatar, profile name, total XP, secret themes, finished-book count, and **per-book reading-progress records**.

**📍 Continue reading, even after a reinstall** — each book's current position is stored with the exact identity of its EPUB file. After restoring, just re-import the books: each one opens exactly where you left it — finished state, favorites, and collection membership come back too. Even deleting a book from the library and re-importing it keeps its place. Private-shelf books are excluded from the records, because the backup file is not encrypted.

**Security & validation**

- Full validation **before** any change is applied: SHA-256 hash per file + a whole-package integrity checksum
- An incomplete or tampered file is rejected and leaves no trace on the app

**Merge rules on restore**

| Data | Merge rule |
|---|---|
| 📕 Finished books | **Summed** with the current count |
| ⭐ Total XP | Only **up** (max of both sides) |
| 🔓 Secret themes | **Union** |
| 🔤 Fonts | Duplicates skipped by hash |
| 📍 Per-book reading records | **Higher** progress wins; progress never goes back, and finished state is sticky |

After a restore, a clear report is shown: rank change, new book total, and fonts added.

---

<a id="structure"></a>

## 🗂️ Project Structure

```
Novelfa/
├── android/                     # Android version (Kotlin + Compose)
│   ├── app/                     # Composition root: MainActivity, NavGraph, Application
│   ├── core/
│   │   ├── domain/              # Domain + data models (pure Kotlin)
│   │   ├── common/              # Resources, assets, shared utilities
│   │   ├── parser/              # EPUB, PDF, DOCX, TXT and CBZ parsing + native libs
│   │   ├── data/                # Database (Room), settings (DataStore), backup
│   │   └── ui/                  # Themes, ranks, particles, decorative effects
│   ├── feature/
│   │   ├── reader/              # Text reading engine (WebView) + native page viewer (PDF/CBZ)
│   │   ├── library/             # Library and collections
│   │   └── settings/            # Settings and profile
│   └── task.cmd                 # Windows build tool (Debug / Release + output check)
├── docs/                        # Release guide and development plan documents
├── LICENSE                      # GPL-3.0 license
├── README.md                    # Persian version
└── README.en.md                 # This file (English)
```

---

<a id="tech"></a>

## 🛠️ Tech Stack

| | 📱 Android |
|---|---|
| **Language** | Kotlin 2.0.20 |
| **UI** | Jetpack Compose · Material 3 |
| **Framework** | Android SDK 35 (min 29) |
| **Book rendering** | Android WebView for text books · native PDFium for PDF and comics |
| **Images** | Native AVIF decoder (libavif) + Coil |
| **Storage** | Room + DataStore |
| **Build** | Gradle (AGP 8.5.2) |

---

<a id="build"></a>

## 🚀 Build & Run

Inside the [`android/`](android/) folder, run `task.cmd` — it builds Debug or Release, checks the outputs (APK/AAB), and reports the result in color. Opening the folder in Android Studio and running `assembleDebug` works too:

```bash
cd android
gradlew.bat assembleDebug
```

> 📦 Package: `com.novelfa.reader` · ‎`minSdk 29` · ‎`targetSdk 35` · official 2.0.0.0 (vc34)

> ⚠️ Release outputs are **unsigned** unless a keystore is configured; never upload an unsigned APK to Play (guide: [`docs/PLAY-RELEASE.md`](docs/PLAY-RELEASE.md)).

---

<a id="credits"></a>

## 🙏 Credits

This project is built on **[NovelFaReader](https://github.com/ali1234536/NovelFaReader)** by **[ali1234536](https://github.com/ali1234536)** — the Windows reader Novelfa was born from. My sincere thanks to Ali for creating and publishing the original project; without it, this work would not exist. 🌹

**The Android version** — a complete native rebuild for mobile — and the maintenance of this repository are by **[AsterLywin](https://github.com/AsterLywin)**.

Novelfa's comic section is inspired by **[Koma](https://github.com/esmail-mkh/Koma)** by **[esmail-mkh](https://github.com/esmail-mkh)** (MIT license) — the comic settings, per-series profiles and the chrome/drawer layout, redesigned in Novelfa's own style. My thanks to Esmail for building and freely sharing Koma. 🌹
