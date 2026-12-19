# Theme unlock system (star gate) — portable spec

This is the theme-distribution system Novelfa (Android) uses since
2026-12-17, written so it can be ported back to the Windows app
(EpubReader / NovelFaReader, WPF) as-is. It replaces the old gates
(finished-books rank, XP-title gate) as the *unlock* rule; those
values remain only for stats/display and for the one-time
grandfather capture (§5).

Android reference implementation (pure JVM, no Android imports in
the logic): `domain/XpRank.kt` (`xpForStep`, titles),
`domain/CharacterThemes.kt` (theme table, secret codes,
`PreStarGateThemeIds`), `domain/RankService.kt` (`isUnlocked`,
`freshStarUnlocks`, grandfathering).

## 1. The 75 steps

There are 15 XP titles × 5 stars = **75 steps** (75-step table,
2026-12-18, replacing the 60-step distribution). Entering a title
is star 1; each further 20% of the XP span to the next title is
+1 star. The last title's implicit span is 12,500 XP, so its
star 5 lands exactly on the 50,000 XP cap; prestige (eternity
marks, +10,000 XP each) starts past the cap.

**One theme per step, never two.** A theme owns a unique
`(stepTitle, stepStar)` pair (title 0..14, star 1..5); its step
index is `stepTitle * 5 + (stepStar - 1)` (0..74). Steps with no
theme stay empty for future themes — adding a theme means giving
it a free step, never moving an existing theme. The deliberate
exceptions were the density rebalance and the 75-step table of
2026-12-18 (§4); themes earned under the old thresholds are
grandfathered by the step-75 migration (§5), so no already-
unlocked theme relocks. Secret codes are unchanged.

Title thresholds (min XP): 0, 50, 150, 400, 1000, 2000, 3500,
5750, 9000, 13000, 17500, 23000, 29000, 35000, 40000.

## 2. Step threshold formula

```
span(title)   = titles[title+1].minXp - titles[title].minXp   (title < 14)
              = 12500                                          (title = 14)
xpForStep(title, star) = titles[title].minXp + (star - 1) * span(title) / 5
```

Integer division; all spans divide by 5 exactly, so thresholds are
exact and strictly increasing with step index. This is the same
rule the level display uses (stars = 1 + 20%-steps inside the
title), so "title X ★N" on a locked row is exactly the level at
which the theme opens.

## 3. Unlock paths (any one opens the theme)

A theme is unlocked iff at least one holds:

1. **Star step** — `totalXp >= xpForStep(theme.stepTitle, theme.stepStar)`.
2. **Secret code** — the theme id is in the persisted secret set.
   Typing a code in the library search box adds it (matching: the
   trailing run of ASCII letters, upper-cased, must *end with* a
   code; no code may be a suffix of another, or the first match
   wins wrongly — e.g. yotsugi's code is `ONONOKI` because
   `YOTSUGI` ends with `TSUGI`).
3. **Grandfathered** — the theme id is in the persisted
   grandfathered set (§5). Grandfathered themes never relock,
   even if XP later reads back lower.

Nothing else unlocks: the legacy finished-books rank and the old
XP-title gate no longer open themes.

**Hidden themes:** a theme with legacy `requiredRank >= 99`
(reif, julius, throne) is secret-only in *visibility*: while
locked it does not appear in the picker at all. It still has a
normal star step and opens by any path above.

## 4. Current assignment (47 of 75 steps filled)

18 themes predate the star gate; 29 came from upstream `07f935c`
(2026-12-18). Empty steps (28): 1, 2, 3, 4, 5, 6, 7, 8, 9, 10, 11, 13, 17, 23, 27, 33, 37, 43, 47, 53, 56, 58, 61, 63, 66, 68, 71, 73.

**75-step table (2026-12-18, Aster's order).** Even after the
density rebalance the 47 themes on 60 steps were too dense, so
the ladder grew to 15 titles / 75 steps with a 50,000-XP cap
(three new top titles: خدای کتابخانه / God of the Library,
نگهبان ابدیت / Keeper of Eternity, فراتر از داستان / Beyond
the Story). The 47 themes keep their exact prestige order;
`subaru` stays the free starter, the first earnable theme
(`candle`) needs 250 XP, the median theme (`shaula`, 24th of
47) sits at 9,000 XP, and `throne` tops the table at 50,000.
Themes earned under the previous 60-step thresholds are
grandfathered (§5), secret codes are unchanged, and prestige
starts past 50,000.

Earn-rate sanity: achievements pay 1,120 XP over a whole
lifetime and quests at most 27 XP/day + 120 XP/week, so quests
alone can never carry the curve — reading XP (about 1 XP per
~2,000-word chapter) remains the real engine, exactly as
intended.

| Step | Title # | Title | Star | XP needed | Theme id |
|---:|---:|---|---:|---:|---|
| 0 | 0 | Newcomer / تازه‌وارد | 1 | 0 | subaru |
| 1 | 0 | Newcomer / تازه‌وارد | 2 | 10 | — |
| 2 | 0 | Newcomer / تازه‌وارد | 3 | 20 | — |
| 3 | 0 | Newcomer / تازه‌وارد | 4 | 30 | — |
| 4 | 0 | Newcomer / تازه‌وارد | 5 | 40 | — |
| 5 | 1 | Library Passerby / رهگذر کتابخانه | 1 | 50 | — |
| 6 | 1 | Library Passerby / رهگذر کتابخانه | 2 | 70 | — |
| 7 | 1 | Library Passerby / رهگذر کتابخانه | 3 | 90 | — |
| 8 | 1 | Library Passerby / رهگذر کتابخانه | 4 | 110 | — |
| 9 | 1 | Library Passerby / رهگذر کتابخانه | 5 | 130 | — |
| 10 | 2 | Book Lover / کتاب‌باز | 1 | 150 | — |
| 11 | 2 | Book Lover / کتاب‌باز | 2 | 200 | — |
| 12 | 2 | Book Lover / کتاب‌باز | 3 | 250 | candle |
| 13 | 2 | Book Lover / کتاب‌باز | 4 | 300 | — |
| 14 | 2 | Book Lover / کتاب‌باز | 5 | 350 | aurora |
| 15 | 3 | Bookworm / کتاب‌خور | 1 | 400 | petra |
| 16 | 3 | Bookworm / کتاب‌خور | 2 | 520 | mayoi |
| 17 | 3 | Bookworm / کتاب‌خور | 3 | 640 | — |
| 18 | 3 | Bookworm / کتاب‌خور | 4 | 760 | sodachi |
| 19 | 3 | Bookworm / کتاب‌خور | 5 | 880 | kanbaru |
| 20 | 4 | Story Hunter / شکارچی داستان | 1 | 1000 | todd |
| 21 | 4 | Story Hunter / شکارچی داستان | 2 | 1200 | aldebaran |
| 22 | 4 | Story Hunter / شکارچی داستان | 3 | 1400 | yotsugi |
| 23 | 4 | Story Hunter / شکارچی داستان | 4 | 1600 | — |
| 24 | 4 | Story Hunter / شکارچی داستان | 5 | 1800 | kai |
| 25 | 5 | Librarian / کتابدار | 1 | 2000 | garfiel |
| 26 | 5 | Librarian / کتابدار | 2 | 2300 | ram |
| 27 | 5 | Librarian / کتابدار | 3 | 2600 | — |
| 28 | 5 | Librarian / کتابدار | 4 | 2900 | nadeko |
| 29 | 5 | Librarian / کتابدار | 5 | 3200 | natsumi |
| 30 | 6 | Lost in Worlds / غرق‌شده در دنیاها | 1 | 3500 | effie |
| 31 | 6 | Lost in Worlds / غرق‌شده در دنیاها | 2 | 3950 | anastasia |
| 32 | 6 | Lost in Worlds / غرق‌شده در دنیاها | 3 | 4400 | rem |
| 33 | 6 | Lost in Worlds / غرق‌شده در دنیاها | 4 | 4850 | — |
| 34 | 6 | Lost in Worlds / غرق‌شده در دنیاها | 5 | 5300 | meme |
| 35 | 7 | Keeper of the Forbidden Library / نگهبان کتابخانه‌ی ممنوعه | 1 | 5750 | kaiki |
| 36 | 7 | Keeper of the Forbidden Library / نگهبان کتابخانه‌ی ممنوعه | 2 | 6400 | otto |
| 37 | 7 | Keeper of the Forbidden Library / نگهبان کتابخانه‌ی ممنوعه | 3 | 7050 | — |
| 38 | 7 | Keeper of the Forbidden Library / نگهبان کتابخانه‌ی ممنوعه | 4 | 7700 | hanekawa |
| 39 | 7 | Keeper of the Forbidden Library / نگهبان کتابخانه‌ی ممنوعه | 5 | 8350 | ougi |
| 40 | 8 | Library Legend / افسانه‌ی کتابخانه | 1 | 9000 | shaula |
| 41 | 8 | Library Legend / افسانه‌ی کتابخانه | 2 | 9800 | cecilus |
| 42 | 8 | Library Legend / افسانه‌ی کتابخانه | 3 | 10600 | cassie |
| 43 | 8 | Library Legend / افسانه‌ی کتابخانه | 4 | 11400 | — |
| 44 | 8 | Library Legend / افسانه‌ی کتابخانه | 5 | 12200 | vincent |
| 45 | 9 | Sage of Pleiades / دانای پلایادس | 1 | 13000 | beatrice |
| 46 | 9 | Sage of Pleiades / دانای پلایادس | 2 | 13900 | roswaal |
| 47 | 9 | Sage of Pleiades / دانای پلایادس | 3 | 14800 | — |
| 48 | 9 | Sage of Pleiades / دانای پلایادس | 4 | 15700 | nephis |
| 49 | 9 | Sage of Pleiades / دانای پلایادس | 5 | 16600 | priscilla |
| 50 | 10 | Monster of Pleiades / هیولای پلایادس | 1 | 17500 | gta |
| 51 | 10 | Monster of Pleiades / هیولای پلایادس | 2 | 18600 | volcanica |
| 52 | 10 | Monster of Pleiades / هیولای پلایادس | 3 | 19700 | reid |
| 53 | 10 | Monster of Pleiades / هیولای پلایادس | 4 | 20800 | — |
| 54 | 10 | Monster of Pleiades / هیولای پلایادس | 5 | 21900 | nadeko_medusa |
| 55 | 11 | Devourer of Worlds / بلعنده‌ی جهان‌ها | 1 | 23000 | julius |
| 56 | 11 | Devourer of Worlds / بلعنده‌ی جهان‌ها | 2 | 24200 | — |
| 57 | 11 | Devourer of Worlds / بلعنده‌ی جهان‌ها | 3 | 25400 | araragi |
| 58 | 11 | Devourer of Worlds / بلعنده‌ی جهان‌ها | 4 | 26600 | — |
| 59 | 11 | Devourer of Worlds / بلعنده‌ی جهان‌ها | 5 | 27800 | hitagi |
| 60 | 12 | God of the Library / خدای کتابخانه | 1 | 29000 | sunless |
| 61 | 12 | God of the Library / خدای کتابخانه | 2 | 30200 | — |
| 62 | 12 | God of the Library / خدای کتابخانه | 3 | 31400 | emilia |
| 63 | 12 | God of the Library / خدای کتابخانه | 4 | 32600 | — |
| 64 | 12 | God of the Library / خدای کتابخانه | 5 | 33800 | shinobu |
| 65 | 13 | Keeper of Eternity / نگهبان ابدیت | 1 | 35000 | echidna |
| 66 | 13 | Keeper of Eternity / نگهبان ابدیت | 2 | 36000 | — |
| 67 | 13 | Keeper of Eternity / نگهبان ابدیت | 3 | 37000 | satella |
| 68 | 13 | Keeper of Eternity / نگهبان ابدیت | 4 | 38000 | — |
| 69 | 13 | Keeper of Eternity / نگهبان ابدیت | 5 | 39000 | mongrel |
| 70 | 14 | Beyond the Story / فراتر از داستان | 1 | 40000 | tsugi |
| 71 | 14 | Beyond the Story / فراتر از داستان | 2 | 42500 | — |
| 72 | 14 | Beyond the Story / فراتر از داستان | 3 | 45000 | reif |
| 73 | 14 | Beyond the Story / فراتر از داستان | 4 | 47500 | — |
| 74 | 14 | Beyond the Story / فراتر از داستان | 5 | 50000 | throne |

Secret codes: every theme has one (table in
`CharacterThemes.SecretCodes`); upstream codes are kept verbatim,
later themes follow the same pattern (theme name upper-cased,
adjusted only to avoid suffix collisions).

## 5. Grandfathering (migration from the old gates)

Users who had already unlocked a theme under the old gates must
never lose it. One-time migration, run at a point where the
stored progress is fully loaded (never on an unloaded/default
cache — it would capture nothing and latch):

```
grandfathered = { theme.id | theme in PreStarGateThemes
                  and (legacyRank >= theme.requiredRank
                       or xpTitle(totalXp) >= theme.xpTitle
                       or theme.id in secretSet) }
persist grandfathered (CSV), latch StarGateMigrated = 1
```

**Only pre-star-gate themes are eligible.** `PreStarGateThemeIds`
is the frozen set of the 18 themes that existed before
2026-12-17 (subaru, ram, rem, beatrice, otto, emilia, julius,
gta, echidna, tsugi, reif, sunless, mongrel, throne, nephis,
cassie, effie, kai). A theme added later was never unlockable by
the old gates — its `requiredRank`/`xpTitle` fields merely mirror
its star step — so capturing it would hand it out for free. This
matters twice: a user who migrates *after* new themes shipped,
and a backup restore, which re-runs the capture with the restored
evidence (finished records / XP ledger) so a restore can never
relock what the backup's owner had. Both paths must filter by
the frozen set. **Never add a new theme to the frozen set.**

Before the migration has run (first frames after update), legacy
themes answer by the old rule so nothing flickers locked;
post-star-gate themes already answer by §3.

**Step-75 capture.** The 75-step table raised most thresholds,
so a second one-time capture (latch `Step75Migrated`) merges
every theme whose OLD 60-step threshold (`LegacyStepXp` in
`RankService.kt`) the total XP had already crossed into the
grandfathered set — for all 47 themes, pre-star or not, because
those were genuinely earned by XP. The backup-restore re-run
applies the same capture with the restored XP. Already-unlocked
themes never relock; secret codes are untouched.

## 6. Persistence & backup semantics

Four persisted values (string store; CSV of theme ids):

| Key | Meaning |
|---|---|
| `SecretThemes` | ids unlocked by secret code |
| `GrandfatheredThemes` | ids captured by §5 (union-only) |
| `StarGateMigrated` | `"1"` once §5 has run |
| `Step75Migrated` | `"1"` once the step-75 capture has run |

Backup: `secretThemes` and `grandfatheredThemes` travel as JSON
arrays in the profile section (additive fields; old backups
without them parse as empty). Restore semantics are **union** for
both sets — a restore can only add unlocks, never remove — and
ids are validated against the known theme table before union.
After a restore, re-run the §5 capture with the restored
evidence (frozen set only) so old-gate unlocks the backup proves
survive the star gate. Total XP itself is never taken from the
backup number; it is re-derived from the XP ledger (separate
system), and star-step unlocks follow from it.

## 7. Celebration (fresh unlocks)

When total XP rises, the themes to announce are those whose step
threshold was crossed since the last celebration and that were
not already the user's:

```
fresh(celebratedXp, totalXp) =
    themes where celebratedXp < xpForStep(theme) <= totalXp
             and theme.id not in secretSet
             and theme.id not in grandfatheredSet
    sorted by step index
```

`celebratedXp` is persisted and only moves up, after the
celebration is shown. Themes whose step was already passed before
they existed (e.g. a new theme below a veteran's XP) unlock
silently — no celebration spam for old progress.

## 8. Locked-row display

A locked theme row names its exact step: «با عنوان «{title}» و
★{star} باز می‌شود» / `Unlocks at "{title}" ★{star}`, with
progress `totalXp / xpForStep(...)`. The "next theme" hint is the
locked, non-hidden theme with the lowest step threshold.

## 9. C# sketch (Windows port)

```csharp
public static class ThemeUnlock
{
    // Title min-XP thresholds, index = title 0..14.
    public static readonly int[] TitleMinXp =
        { 0, 50, 150, 400, 1000, 2000, 3500, 5750, 9000, 13000,
          17500, 23000, 29000, 35000, 40000 };
    public const int LastTitleSpanXp = 12500; // star 5 = 50,000 cap
    public const int MarkStepXp = 10000;      // prestige past cap

    public static int XpForStep(int title, int star)
    {
        title = Math.Clamp(title, 0, 14);
        star = Math.Clamp(star, 1, 5);
        int span = title < 14 ? TitleMinXp[title + 1] - TitleMinXp[title]
                              : LastTitleSpanXp;
        return TitleMinXp[title] + (star - 1) * span / 5;
    }

    // Theme: Id, StepTitle, StepStar, RequiredRank (legacy),
    // XpTitle (legacy). SecretOnly = RequiredRank >= 99 (hidden
    // while locked).
    public static bool IsUnlocked(Theme t, int totalXp,
        ISet<string> secret, ISet<string> grandfathered) =>
        grandfathered.Contains(t.Id)
        || secret.Contains(t.Id)
        || totalXp >= XpForStep(t.StepTitle, t.StepStar);

    // Frozen: themes that existed before the star gate. Never add.
    public static readonly HashSet<string> PreStarGateThemeIds = new()
    {
        "subaru","ram","rem","beatrice","otto","emilia","julius",
        "gta","echidna","tsugi","reif","sunless","mongrel","throne",
        "nephis","cassie","effie","kai"
    };

    // One-time capture (also re-run after backup restore).
    public static HashSet<string> CaptureGrandfathered(
        IEnumerable<Theme> themes, int legacyRank, int xpTitle,
        ISet<string> secret, ISet<string> existing)
    {
        var set = new HashSet<string>(existing);
        foreach (var t in themes)
            if (PreStarGateThemeIds.Contains(t.Id)
                && (legacyRank >= t.RequiredRank
                    || xpTitle >= t.XpTitle
                    || secret.Contains(t.Id)))
                set.Add(t.Id);
        return set;
    }

    public static List<Theme> FreshUnlocks(IEnumerable<Theme> themes,
        int celebratedXp, int totalXp,
        ISet<string> secret, ISet<string> grandfathered) =>
        themes.Where(t =>
                XpForStep(t.StepTitle, t.StepStar) > celebratedXp
                && XpForStep(t.StepTitle, t.StepStar) <= totalXp
                && !secret.Contains(t.Id)
                && !grandfathered.Contains(t.Id))
            .OrderBy(t => t.StepTitle * 5 + (t.StepStar - 1))
            .ToList();
}
```

Porting checklist: add `StepTitle`/`StepStar` to the theme table
(values in §4), persist the four keys in §6, run §5 once after
settings load, switch every unlock check to `IsUnlocked`, feed
celebrations from `FreshUnlocks`, and label locked rows per §8.
