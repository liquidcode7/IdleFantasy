# Combat styles: one curve, and everyone pays at the top

Hi Tristin. While playing Idle Fantasy, I got the sense that magic isn't as good as the other combat styles. That hunch is my whole contribution here.

**I used AI for the rest.** Claude, Anthropic's AI model, running in Claude Code, did the measuring, found the causes, designed the changes, and wrote the code, the tests and this document. I'm not claiming any of that as my own work. Please review it with that in mind. The automated tests pass, but nobody has played these changes on a device yet.

The patch notes come first if you just want to skim. The numbers and the reasoning follow, starting at [What prompted this](#what-prompted-this).

## Patch notes

**In one line:** melee leads early, ranged and magic catch up around level 60–70 and finish about 10% ahead, and at the top every style pays for its best damage.

| Share of melee's damage, no potions | Ranged | Magic, paying runes |
|---|---|---|
| Dungeons, levels 6–30 | 49% → 89% | 142% → 89% |
| Dungeons, levels 71–99 | 124% → 110% | 144% → 104% |
| Tower floor 250, Elder gear | 48% → 114% | 48% → 110% |

**New**
- Elder hide set for ranged and Elder robe set for magic, each with a ring and amulet (crafting 85–90).
- Runite sapphire, emerald and ruby rings and necklaces (crafting 80 and 84).
- Elder Blade Oil (herblore 93): +10% melee max hit. Each melee session burns one, and it stacks with potions.

**Magic**
- Magic level and gear now both raise spell damage, the way strength works for melee.
- Paying runes gives a bigger hit than using a free-rune staff.
- Magic potions raise damage as well as accuracy.
- Robes, magic jewelry and endgame staves have much higher damage stats.
- Some spell base hits moved a little. Wind strike drops from 3 to 1, so mages at levels 1–5 are much weaker.
- Staff of Blood, the arcane staff and the bloomwood staff attack every 2.0s, up from 1.5s, and lose some damage.

**Ranged**
- Most bow strength moved into hides and emerald jewelry. A shortbow without hides hits for less than before.
- Tower Crossbow and the heirloom longbow are stronger.
- Glacial Longbow drops to about maple tier. Its level requirement is unchanged.

**Melee**
- Existing melee gear and the melee formula are unchanged.

**Enchanting and Elder Isle**
- Legendary scrolls now cost 3 Elder Essence, whether crafted or fused.
- The Last Elder gate and the full-set quest accept any one complete Elder style set.
- Sigil bonuses count one stone per slot across all three Elder sets, so owning more sets doesn't raise the cap.

**Fixes**
- The dungeon survival rating now counts magic damage gear. It was rating mages too low.
- Embedding or removing a sigil stone is now a single save, so a double tap or a crash can't duplicate or lose one.

**Saves:** no migrations and no renamed items. Existing enchants stay, but a Power roll on a bow is now worth less, and one on hides or robes is worth more.

The smaller nerfs and trade-offs are in [Things you might not like](#things-you-might-not-like).

## What prompted this

It started with a feeling that magic falls behind. Claude measured it, and the picture is more mixed than that.

Magic is actually ahead while leveling: when it pays runes, it out-damages melee in all but two dungeons. In the Elder era that flips. On the Tower and against bosses, magic does about half of what melee does with equivalent gear. It's too strong early and too weak at the top.

Ranged has it worse. It trails melee for most of the game, gets a short good window in the level 82 to 99 dungeons, and then lands at about half of melee on the Tower and against every boss, same as magic.

## What was measured

Claude wrote a test harness that runs the game's own `CombatSimulator` and `MagicDamage` code against the shipped JSON. For every dungeon, it builds each style's best setup a player could own at that level, then takes expected DPS against that dungeon's spawn table. It does the same on Tower floors 1, 100, 250, 500 and 1000, and against all 16 bosses, with level 99 Elder-era gear and with fully enchanted gear. Everything below is "style DPS as a share of melee DPS at the same stage", with no potions. The raw rows are in [`docs/combat-balance/baseline/`](docs/combat-balance/baseline/).

**Dungeons, today.** Median across the dungeons in each level group:

| Levels | Ranged | Magic, paying runes | Magic, free runes |
|---|---|---|---|
| 6–30 | 49.0% | 141.6% | 112.1% |
| 31–59 | 75.4% | 150.5% | 129.0% |
| 60–70 | 79.7% | 125.2% | 102.5% |
| 71–99 | 123.7% | 144.0% | 116.3% |

At level 1 it's even sharper: magic does 135–156% of melee paying runes, and 249–263% with an elemental staff. Ranged sits between 27.9% and 79.7% of melee in every dungeon up to level 62, and first passes melee at the level 82 Frozen Citadel.

**Tower floor 250, today.** All combat skills 99. "Elder era" is maxed heirlooms with the Elder armor, unenchanted. "Enchanted" is the best enchantable gear with double Legendary Empowered on every piece that can take it.

| Tier | Melee max hit | Ranged | Magic, paying runes | Magic, free runes |
|---|---|---|---|---|
| Elder era | 379 | 48.4% (max hit 139) | 47.8% (max hit 113) | 42.9% (max hit 103) |
| Enchanted | 556 | 47.8% (max hit 200) | 42.4% (max hit 143) | 43.2% (max hit 148) |

**Bosses, today.** Solo kill time as a multiple of melee's, across 16 bosses and both tiers: ranged takes 1.91 to 2.18 times as long, magic 1.85 to 2.50 times.

![Dungeon curve before](docs/combat-balance/charts/curve-before.svg)

## Why it happens

It comes down to the formula, the gear and the enchants.

**The formula.** Melee and ranged max hit is `1 + eff * (str + 64) / 640`. Strength gear shows up in both factors, so level and gear multiply and damage grows quickly as gear improves. Magic was `spell.maxHit + sum(magic_damage_bonus)`: flat, additive, and magic level did nothing for damage. Spell base hits are big early, so magic leads. Then melee's curve takes off and magic's doesn't.

**The gear.** Ranged and magic armor carried almost no damage stat. Hides gave 0 to 7 ranged strength a piece and robes 0 to 2 magic damage. Melee armor goes from 11–13 strength a piece (grove) to 20 (volcanic) to 29–32 (Elder). The Elder set alone gives melee +172 strength, and nothing like it existed for the other two. Crafted jewelry topped out at platinum.

**The enchants.** Power is a percentage of the item's own bonus (2–22%, and 25–40% for Empowered). Twenty percent of a robe's +1 is nothing. So the enchanting endgame, which is how you're meant to get past the Elder set, multiplied melee's big numbers and left the other styles where they were.

Ranged also had its strength in the bow instead of the armor, so it scaled with whatever bow you had and not much else.

## The proposed rule

Melee is easy to pick up. You swing a sword and it works, so melee should lead early.

Magic is studied and ranged is practiced. They start behind, catch melee around level 60–70, and finish about 10% ahead.

At the top, everyone pays for that last 10%. Ranged burns arrows, magic burns runes, and melee gets a new consumable, Elder Blade Oil. Free-rune magic and melee without oil sit at about 100%.

As bands, all against melee at the same stage (these live in `BalanceBands.kt`):

| Levels | Ranged and magic paying runes | Magic, free runes |
|---|---|---|
| 6–30 | 80–95% | 72–90% |
| 31–59 | 85–105% | 78–98% |
| 60–70 | 95–108% | 85–100% |
| 71–99, Tower Elder and enchanted | 103–117% | 93–107% |
| Bosses (kill time vs melee) | 80–105% | |

Each dungeon level group passes when the median dungeon is inside the band and every single dungeon is within 12 points of it. Dungeons at the same level have different defenses, so some favor one style. That variety is part of the game, so the bands leave room for it. The median keeps the curve honest. Levels 1 to 5 aren't banded, because a 1-point change on a max hit of 3 moves the ratio by 30%. There the test only checks that melee stays ahead.

## What changes

**Magic formula** (`simulator/MagicDamage.kt`). Spell max hit is now `spellBase + (magicLevel + gear) * (gear + 16) / 640`, with the curve part 10% bigger when the cast pays runes. Same shape as melee, with a smaller offset because spells carry their own base damage. Every place that built a spell max hit (12 of them) now calls `MagicDamage.spellMaxHit`, so the formula lives in one spot.

**Magic potions count** (`CombatViewModel`, `TowerViewModel`, `QueuedSessionStarter`). A magic potion now raises the magic level fed into the formula, the way a strength potion feeds melee. Before, it only helped accuracy.

**Spell base hits** (`spells.json`). Small nudges where a band needed them: wind strike 3 → 1, wind wave 16 → 13, mind wave 27 → 23, and a handful of ±1 or ±2 changes elsewhere. The strikes from fire strike up each gained 1, so from fire strike on every strike hits harder than the one before it. Earth strike still ties water strike, as it does today.

**Ranged and magic gear** (`equipment.json`). Crafted hides now carry 5–13 ranged strength a piece and crafted robes up to 18 magic damage, on roughly melee's scale. Ranged strength moved out of the bows and into the hides, so bows mostly bring accuracy and the armor brings damage. Crafted gem jewelry carries real numbers too. Raid, Tower and heirloom ranged and magic weapons got raised so they still sit at the top of their tier.

**New Elder sets** (`equipment.json`, `recipes/crafting.json`, `ElderContent.kt`). An Elder hide set and an Elder robe set, each with a ring and amulet, crafted at 85–90. The armor takes wyvern hide or shadow silk with Elder Essence and ancient sigils, and the jewelry takes starforged bars, an Elder gem and sigils. The Elder Armor Master lists them by style. They use the `elder_` prefix, so your can't-enchant rule covers them as is.

**Runite jewelry** (`equipment.json`, `recipes/crafting.json`). Runite sapphire, emerald and ruby rings (crafting 80) and necklaces (84), one damage stat each for magic, ranged and melee. This is the crafted tier that, fully enchanted, gets past Elder.

**Elder Blade Oil** (`simulator/BladeOil.kt`, `recipes/herblore.json`). Herblore 93, made from Elder Essence, a Starwood Log and a Void Lotus. You coat the blade before the fight, so it isn't a potion and stacks with any of them, overload included. A melee session burns one at the start if you own any, and gets +10% max hit. Ranged and magic sessions never touch it. It's consumed in the same places potions are, so queued Tower runs and offline worker sessions don't use oil, the same as they don't use potions.

**Legendary scrolls need Elder Essence** (`recipes/enchanting.json`, `Enchanting.LEGENDARY_FUSE_EXTRA`). The Legendary scroll is the only tier that rolls Empowered, and that's what lets enchanted crafted gear pass the Elder sets. Requiring Elder Essence (in the recipe and when fusing four Mythics up) means you have to have been to Elder Isle first. Already-enchanted items keep their rolls, though some rolls are now worth more or less than before (see below).

## Before and after

![Dungeon curve after](docs/combat-balance/charts/curve-after.svg)

**Dungeons**, median per level group, no potions:

| Levels | Ranged before → after | Magic (runes) before → after | Magic (free) before → after |
|---|---|---|---|
| 6–30 | 49.0% → 88.7% | 141.6% → 88.5% | 112.1% → 76.7% |
| 31–59 | 75.4% → 94.1% | 150.5% → 101.2% | 129.0% → 90.6% |
| 60–70 | 79.7% → 98.2% | 125.2% → 97.6% | 102.5% → 86.9% |
| 71–99 | 123.7% → 109.8% | 144.0% → 103.7% | 116.3% → 97.7% |

With each style's best potion the medians move by at most 3 points and stay in band. At 60–70 ranged and rune magic sit just under melee, and from 71 they're ahead. Single dungeons still vary: magic paying runes runs from 75.0% of melee in the Spider Den to 116.6% at Volcano Peak, which is the per-dungeon variety mentioned above.

**Tower floor 250**, no potions:

| Tier | Ranged before → after | Magic (runes) before → after | Magic (free) before → after |
|---|---|---|---|
| Elder era | 48.4% → 114.4% (max hit 139 → 328) | 47.8% → 110.0% (113 → 261) | 42.9% → 95.3% (103 → 230) |
| Enchanted | 47.8% → 109.0% (200 → 379) | 42.4% → 108.5% (143 → 368) | 43.2% → 101.7% (148 → 351) |

Melee's numbers don't move (379 and 556). The other floors are in the appendix and land in the same band.

![Tower tiers](docs/combat-balance/charts/tower-tiers.svg)

**Bosses.** Kill time as a share of melee's, across all 16 bosses and both tiers: ranged goes from 1.91–2.18× to 0.81–0.95×, magic from 1.85–2.50× to 0.80–0.99×.

Every number here is in [`docs/combat-balance/APPENDIX.md`](docs/combat-balance/APPENDIX.md), with per-dungeon and per-boss tables. Other charts: [max hit by level](docs/combat-balance/charts/maxhit-by-level.svg), [boss kill times](docs/combat-balance/charts/boss-ttk.svg), [potions on and off](docs/combat-balance/charts/potions.svg) and [the gear ladder](docs/combat-balance/charts/gear-ladder.svg).

## Things you might not like

These are the trade-offs, so you don't have to find them yourself.

- Mage at levels 1 to 5 drops from 107–263% of melee to 36–53%. That's the wind strike cut (3 → 1) and the new formula. Everyone sits on a max hit of 1 to 3 there, so there's no middle ground: wind strike at 2 would put a level 1 mage at 100–106% of melee, and the test that keeps melee ahead at levels 1 to 5 forbids that. Ranged still has no setup before level 6, so it wasn't tuned for.
- Staff of Blood, the arcane staff and the bloomwood staff go from 1.5s to 2.0s attacks and lose some magic damage (15 → 12, 15 → 6 and 16 → 3). Their accuracy is unchanged. No damage value kept the faster speed without them dwarfing everything around them.
- Glacial Longbow becomes a maple-tier sidegrade: ranged accuracy 82 → 40, strength 56 → 5, and 1.8s → 2.0s attacks. The level requirement stays at 55 so nobody who owns it loses it.
- Magic Longbow loses strength (60 → 18) and keeps its 92 accuracy. Most bows lose strength for the same reason, since it moved into hides. Someone using a shortbow without hides will do less damage than before. Bow and staff accuracy mostly went up: oak bow 9 → 28, maple shortbow 29 → 41, Tower Crossbow 78 → 100, staff of air 5 → 10, and the basic staff gets 12 where it had none.
- Existing Power enchant rolls stay on their items, but a Power roll is a percentage of the item's own bonus. Ranged strength moved from bows to hides (elven shortbow 55 → 5, yew shortbow 34 → 5, Magic Longbow 60 → 18), so a Power roll on a bow is now worth much less, and one on hides or robes is worth more than it was. Someone who spent their best scrolls on a bow will feel that.
- Petalweave Cape loses its +2 magic damage, and Seers Ring goes from +3 to +1. Both were pushing a band over.
- Reward and raid ranged and magic gear got rescaled. Mostly up, but three pieces went down: Tower Amulet ranged accuracy 10 → 6 and strength 4 → 3, Frostbound Ring ranged accuracy 10 → 4 and strength 4 → 3, and Seedheart Ring magic damage 4 → 2. The Ancient Signet, which only had melee stats, also gets ranged and magic ones (+25 ranged accuracy, +30 ranged strength, +25 magic accuracy, +20 magic damage), so it's worth wearing for every style.
- The Last Elder gate and the full-set quest now accept any one complete Elder style set, so a mage doesn't have to craft plate. If you'd rather require all three, it's a small change in `ElderContent.kt` and `ElderQuests.kt`.
- The seasonal capes (Frostweave, Sunweave, Petalweave) shift ratios a few points when worn. Magic raid staves worn in late dungeons are big outliers, because dungeon stages don't include raid gear.
- A few stages have thin margins. Rune magic at 60–70 has a median of 95.6% with best potions, against a floor of 95%. Volcano Peak's rune magic is 116.6%, about 3 points under the 120% ceiling for a single dungeon at levels 60–70. At the level 99 Abyssal Depths, rune magic is 92.5%: below the band, inside the per-dungeon allowance, and about equal to free runes there (91.9%), so the rune premium vanishes in that one dungeon.
- New strings are English only, and the new items reuse existing icons.
- `LightArmorTest` now expects 64 hide and robe recipes instead of 56 (the two new 4-piece Elder sets), and its material check also reads dungeon rare drops, because ancient sigils come from the Elder Isle dungeons' rare drops. Those are the only changes to existing tests.

## How it was tested, and how to rerun it

The band checks are ordinary unit tests in `CombatBalanceBandsTest`, so they run with everything else:

```
./gradlew testDebugUnitTest
```

On this branch that's 578 tests: 577 pass and one is skipped, the sweep. It's opt-in because it's slow and writes files:

```
BALANCE_SWEEP=1 ./gradlew cleanTestDebugUnitTest testDebugUnitTest --tests '*CombatBalanceSweep*'
```

That writes the CSVs, `APPENDIX.md` and the SVG charts to `app/build/balance/`. The ones in `docs/combat-balance/` are copies. Every check runs twice, once with no potions and once with each style's best potion. The `cleanTestDebugUnitTest` is there because Gradle otherwise treats the test task as up to date and skips the sweep.

`:app:compileReleaseKotlin` passes. `assembleRelease` wasn't run, because it needs your keystore.

## What was left alone, and the knobs

Melee's existing gear is untouched. It's the yardstick. The new runite ruby jewelry gives melee a crafted top tier like the others, and a test keeps melee's best-in-slot from rising more than 5%. Ranged's formula didn't change either; its problem was gear. Prestige, race bonuses and existing potion recipes are as they were. No save migrations, and no item keys were renamed.

If the feel is off, these are the dials:

- `MagicDamage.GEAR_OFFSET` (16): how much magic level matters for lightly geared casters.
- `MagicDamage.CURVE_DIVISOR` (640): the size of the curve overall.
- `MagicDamage.RUNE_COST_BONUS_PCT` (10): the premium for paying runes.
- `BladeOil.DAMAGE_PCT` (10): the oil's melee bonus.
- `Enchanting.LEGENDARY_FUSE_EXTRA` (3 Elder Essence per fuse into Legendary).
- The bands themselves: `BalanceBands.EARLY`, `MID`, `CROSSOVER`, `LATE`, `DUNGEON_ENVELOPE`, `BLADE_OIL_BAND` and `BOSS_TTK_BAND`, in `app/src/test/kotlin/com/fantasyidler/balance/BalanceBands.kt`.

Item stats are plain data in `equipment.json` and the recipe files. Change a number, rerun the sweep, and the charts show where it landed.

Thanks for reading this far. Any of it can change.
