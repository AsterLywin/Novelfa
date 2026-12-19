package com.novelfa.reader.theme
import com.novelfa.reader.domain.AchievementDef
import com.novelfa.reader.domain.Achievements
import com.novelfa.reader.domain.EternityMark
import com.novelfa.reader.domain.CharacterThemes
import com.novelfa.reader.domain.ProgressionSnapshot
import com.novelfa.reader.domain.QuestDef
import com.novelfa.reader.domain.QuestPeriod
import com.novelfa.reader.domain.Quests
import com.novelfa.reader.domain.XpTitle
import com.novelfa.reader.domain.XpLevel
import com.novelfa.reader.domain.localizedDigits
import com.novelfa.reader.domain.prestigeFor
import com.novelfa.reader.domain.rememberPersianUi

import androidx.compose.foundation.layout.Column
import com.novelfa.reader.domain.XpRank
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.novelfa.reader.R

/**
 * Full ranks overview: prestige badge + the evolved current-title
 * emblem at the top, all 15 titles with their XP thresholds and
 * stars, the 10 eternity marks, then (when [progression] is
 * supplied) the daily/weekly quests and the achievements.
 * States per title row: achieved (threshold shown), current
 * (progress bar + XP to the next step), locked (XP required).
 * Opened from the home rank badge and from the settings Progress
 * card. Pure function of [totalXp] + [progression] — no store
 * access, so it always matches the level the header and the
 * settings card show. [progression] defaults to null so existing
 * callers compile unchanged (they just get no quest/achievement
 * sections until they pass a snapshot).
 */
@Composable
fun RanksDialog(
    totalXp: Int,
    isEnglishUi: Boolean,
    onDismiss: () -> Unit,
    progression: ProgressionSnapshot? = null
) {
    val level = remember(totalXp) { XpRank.levelFor(totalXp) }
    val prestige = remember(totalXp) { prestigeFor(totalXp) }
    val persian = rememberPersianUi()
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.ranks_title)) },
        text = {
            Column {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    // Current title's emblem, evolved: glow/aura by
                    // its stars, prestige frame by frame tier.
                    RankIcon(
                        rankIndex = level.titleIndex, size = 52.dp, earned = true,
                        evolutionStars = level.stars,
                        prestigeTier = prestige.frameTier
                    )
                    Spacer(modifier = Modifier.width(12.dp))
                    Column {
                        Text(
                            text = level.icon + " " + level.title.displayName(isEnglishUi),
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.primary
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        StarRow(fill = level.starFill, starSize = 18.dp)
                    }
                }
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = stringResource(R.string.xp_total_label, totalXp)
                        .localizedDigits(persian),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(modifier = Modifier.height(2.dp))
                // Prestige badge: frame-tier name + mark level, and
                // the XP still needed for the next mark.
                Text(
                    text = stringResource(
                        R.string.prestige_label,
                        prestige.displayName(isEnglishUi), prestige.level
                    ).localizedDigits(persian),
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.primary
                )
                Text(
                    text = stringResource(
                        R.string.prestige_next, prestige.xpToNextPrestige
                    ).localizedDigits(persian),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(modifier = Modifier.height(12.dp))
                LazyColumn(modifier = Modifier.heightIn(max = 440.dp)) {
                    items(XpRank.Titles) { title ->
                        RankTitleRow(title = title, level = level, isEnglishUi = isEnglishUi)
                    }
                    item {
                        Spacer(modifier = Modifier.height(16.dp))
                        Text(
                            text = stringResource(R.string.ranks_eternity),
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                    }
                    items(XpRank.EternityMarks) { mark ->
                        RankMarkRow(mark = mark, level = level, isEnglishUi = isEnglishUi)
                    }
                    if (progression != null) {
                        item {
                            Spacer(modifier = Modifier.height(16.dp))
                            Text(
                                text = stringResource(R.string.quests_title),
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.SemiBold
                            )
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(
                                text = stringResource(R.string.quests_daily),
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                        items(Quests.All.filter { it.period == QuestPeriod.DAILY }) { quest ->
                            QuestRow(quest, progression, isEnglishUi, persian)
                        }
                        item {
                            Spacer(modifier = Modifier.height(8.dp))
                            Text(
                                text = stringResource(R.string.quests_weekly),
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                        items(Quests.All.filter { it.period == QuestPeriod.WEEKLY }) { quest ->
                            QuestRow(quest, progression, isEnglishUi, persian)
                        }
                        item {
                            Spacer(modifier = Modifier.height(16.dp))
                            Text(
                                text = stringResource(R.string.achievements_title),
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.SemiBold
                            )
                            Spacer(modifier = Modifier.height(4.dp))
                        }
                        items(Achievements.All) { def ->
                            AchievementRow(def, progression, isEnglishUi, persian)
                        }
                    }
                }
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.close))
            }
        },
        confirmButton = {}
    )
}

@Composable
private fun RankTitleRow(title: XpTitle, level: XpLevel, isEnglishUi: Boolean) {
    val achieved = title.index < level.titleIndex
    val isCurrent = title.index == level.titleIndex
    val locked = !achieved && !isCurrent
    // Drawn fill: achieved titles full, the current title fractional
    // (progress inside it), locked titles empty outlines.
    val fill = when {
        achieved -> 5f
        isCurrent -> level.starFill
        else -> 0f
    }
    // Star gate: each title lists the themes whose unique step
    // sits in it, with their star; title 0 lists none (its theme
    // needs no XP). Secret-only themes stay hidden here too.
    val unlockedThemes = if (title.index > 0) {
        CharacterThemes.All.filter { it.stepTitle == title.index && !it.secretOnly }
            .sortedBy { it.stepStar }
    } else {
        emptyList()
    }
    // The icon must sit level with the TITLE line, not with the middle
    // of the whole multi-line row: the old CenterVertically row centred
    // the 30dp icon on the title + unlocks + progress block, so on rows
    // with extra lines the icon sat a full line below the rank name.
    // The title row (icon + name + stars) is one centred row; the
    // secondary lines live below it, indented under the title.
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 6.dp)
    ) {
        // Baseline-aligned (see rankIconBaselineModifier): centre
        // alignment on the tall Vazirmatn text node left the icon
        // below the rank name.
        Row {
            // Like the eternity marks below (RankMarkRow), each title has
            // its own drawn icon: filled when achieved or current, outline
            // only while locked.
            RankIcon(
                rankIndex = title.index, size = 30.dp, earned = !locked,
                modifier = rankIconBaselineModifier(16.sp)
            )
            Spacer(modifier = Modifier.width(12.dp))
            Text(
                text = title.displayName(isEnglishUi),
                // Trim the font's built-in padding/leading so the
                // rank icon centers on the visible glyphs (same fix
                // as the Settings progress card: Vazirmatn's tall
                // ascent metrics left the icon below the name).
                style = MaterialTheme.typography.bodyLarge.copy(
                    platformStyle = PlatformTextStyle(includeFontPadding = false),
                    lineHeightStyle = LineHeightStyle(
                        alignment = LineHeightStyle.Alignment.Center,
                        trim = LineHeightStyle.Trim.Both
                    )
                ),
                color = if (locked) {
                    MaterialTheme.colorScheme.onSurfaceVariant
                } else {
                    MaterialTheme.colorScheme.onSurface
                },
                modifier = Modifier.weight(1f).alignByBaseline()
            )
            Spacer(modifier = Modifier.width(8.dp))
            StarRow(
                fill = fill, starSize = 15.dp,
                modifier = rankIconBaselineModifier(16.sp)
            )
        }
        Column(modifier = Modifier.padding(start = 42.dp)) {
            if (unlockedThemes.isNotEmpty()) {
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = stringResource(
                        R.string.ranks_unlocks_themes,
                        unlockedThemes.joinToString(
                            if (isEnglishUi) ", " else "، "
                        ) { "${it.displayName(isEnglishUi)} ★${it.stepStar}" }
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.primary
                )
            }
            Spacer(modifier = Modifier.height(2.dp))
            when {
                achieved -> Text(
                    text = stringResource(R.string.ranks_from_xp, title.minXp),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                isCurrent -> {
                    LinearProgressIndicator(
                        progress = { level.progress.toFloat() },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(6.dp)
                            .clip(RoundedCornerShape(3.dp))
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    val nextName = if (level.titleIndex < XpRank.Titles.size - 1) {
                        XpRank.Titles[level.titleIndex + 1].displayName(isEnglishUi)
                    } else {
                        XpRank.eternityMarkFor(level.eternityMarks + 1).displayName(isEnglishUi)
                    }
                    Text(
                        text = stringResource(
                            R.string.xp_more_to,
                            level.xpIntoStep,
                            level.xpStepTotal,
                            nextName
                        ),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                else -> Text(
                    text = stringResource(R.string.ranks_xp_required, title.minXp),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@Composable
private fun RankMarkRow(mark: EternityMark, level: XpLevel, isEnglishUi: Boolean) {
    val pastCap = level.xp >= XpRank.CAP_XP
    val earned = pastCap && mark.index <= level.eternityMarks
    val isCurrent = pastCap && mark.index == level.eternityMarks + 1
    val locked = !earned && !isCurrent
    val markXp = XpRank.CAP_XP + mark.index * XpRank.MARK_STEP_XP
    // Same alignment rule as RankTitleRow above: the mark icon sits
    // level with the mark NAME, not with the middle of the whole
    // multi-line row.
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 6.dp)
    ) {
        Row {
            Text(
                text = mark.displayName(isEnglishUi),
                // Same trim as the title row above: without it the
                // mark icon sat below the mark name.
                style = MaterialTheme.typography.bodyLarge.copy(
                    platformStyle = PlatformTextStyle(includeFontPadding = false),
                    lineHeightStyle = LineHeightStyle(
                        alignment = LineHeightStyle.Alignment.Center,
                        trim = LineHeightStyle.Trim.Both
                    )
                ),
                color = if (locked) {
                    MaterialTheme.colorScheme.onSurfaceVariant
                } else {
                    MaterialTheme.colorScheme.onSurface
                },
                modifier = Modifier.weight(1f).alignByBaseline()
            )
            Spacer(modifier = Modifier.width(8.dp))
            EternityMarkIcon(
                markIndex = mark.index, size = 30.dp, earned = !locked,
                modifier = rankIconBaselineModifier(16.sp)
            )
        }
        Column(modifier = Modifier.padding(end = 38.dp)) {
            Spacer(modifier = Modifier.height(2.dp))
            when {
                earned -> Text(
                    text = stringResource(R.string.ranks_from_xp, markXp),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                isCurrent -> {
                    LinearProgressIndicator(
                        progress = { level.progress.toFloat() },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(6.dp)
                            .clip(RoundedCornerShape(3.dp))
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = stringResource(
                            R.string.xp_more_to,
                            level.xpIntoStep,
                            level.xpStepTotal,
                            mark.displayName(isEnglishUi)
                        ),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                else -> Text(
                    text = stringResource(R.string.ranks_xp_required, markXp),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

/**
 * One quest: name, progress/target + reward, a progress bar, and
 * the claimed check once this period's reward is recorded.
 */
@Composable
private fun QuestRow(
    quest: QuestDef,
    progression: ProgressionSnapshot,
    isEnglishUi: Boolean,
    persian: Boolean
) {
    val progress = progression.progressFor(quest)
    val claimed = progression.isClaimed(quest)
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 6.dp)
    ) {
        Row {
            Text(
                text = quest.displayName(isEnglishUi),
                style = MaterialTheme.typography.bodyLarge,
                color = if (claimed) {
                    MaterialTheme.colorScheme.onSurfaceVariant
                } else {
                    MaterialTheme.colorScheme.onSurface
                },
                modifier = Modifier.weight(1f)
            )
            if (claimed) {
                Text(
                    text = stringResource(R.string.quest_claimed),
                    style = MaterialTheme.typography.bodySmall,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.primary
                )
            }
        }
        Spacer(modifier = Modifier.height(2.dp))
        LinearProgressIndicator(
            progress = {
                if (quest.target <= 0) 1f
                else (progress.toFloat() / quest.target).coerceIn(0f, 1f)
            },
            modifier = Modifier
                .fillMaxWidth()
                .height(6.dp)
                .clip(RoundedCornerShape(3.dp))
        )
        Spacer(modifier = Modifier.height(4.dp))
        Text(
            text = stringResource(
                R.string.quest_progress,
                minOf(progress, quest.target), quest.target, quest.rewardXp
            ).localizedDigits(persian),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

/**
 * One achievement: name + description, tier progress towards the
 * next threshold (or the complete check), and a bar. A hidden
 * achievement stays masked — name AND description, since the
 * description states the secret target — until its first tier is
 * unlocked; its progress numbers are masked with it.
 */
@Composable
private fun AchievementRow(
    def: AchievementDef,
    progression: ProgressionSnapshot,
    isEnglishUi: Boolean,
    persian: Boolean
) {
    val unlockedTiers = def.tiers.indices.count {
        "${def.id}:$it" in progression.unlockedAchievements
    }
    val masked = def.hidden && unlockedTiers == 0
    val value = Achievements.valueFor(def.metric, progression.stats)
    val complete = unlockedTiers >= def.tiers.size
    // Next threshold still ahead; when complete, the last tier.
    val nextTier = def.tiers.indices.firstOrNull { value < def.tiers[it] }
        ?: def.tiers.lastIndex
    val nextThreshold = def.tiers[nextTier]
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 6.dp)
    ) {
        Row {
            Text(
                text = if (masked) {
                    stringResource(R.string.achievement_hidden_name)
                } else {
                    def.displayName(isEnglishUi)
                },
                style = MaterialTheme.typography.bodyLarge,
                color = if (unlockedTiers == 0) {
                    MaterialTheme.colorScheme.onSurfaceVariant
                } else {
                    MaterialTheme.colorScheme.onSurface
                },
                modifier = Modifier.weight(1f)
            )
            if (complete && !masked) {
                Text(
                    text = stringResource(R.string.achievement_complete),
                    style = MaterialTheme.typography.bodySmall,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.primary
                )
            }
        }
        Spacer(modifier = Modifier.height(2.dp))
        Text(
            text = if (masked) {
                stringResource(R.string.achievement_hidden_desc)
            } else {
                def.displayDesc(isEnglishUi)
            },
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        if (!masked) {
            Spacer(modifier = Modifier.height(4.dp))
            LinearProgressIndicator(
                progress = {
                    if (nextThreshold <= 0) 1f
                    else (value.toFloat() / nextThreshold).coerceIn(0f, 1f)
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(6.dp)
                    .clip(RoundedCornerShape(3.dp))
            )
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = stringResource(
                    R.string.achievement_tier_progress,
                    minOf(unlockedTiers + 1, def.tiers.size), def.tiers.size,
                    minOf(value, nextThreshold), nextThreshold
                ).localizedDigits(persian),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}
