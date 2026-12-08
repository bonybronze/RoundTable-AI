package com.feature.clocktower.game

import com.feature.clocktower.prompt.ClocktowerPrompt
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

class ClocktowerGrimoireTest {

    private fun samplePlayers(roles: List<ClocktowerRole>): List<ClocktowerPlayer> =
        roles.mapIndexed { idx, role ->
            ClocktowerPlayer(
                seat = idx + 1,
                friendId = "f${idx + 1}",
                name = "玩家${idx + 1}",
                trueRole = role,
                effectiveRole = role,
                apparentRole = if (role == ClocktowerRole.DRUNK) ClocktowerRole.EMPATH else role,
            )
        }

    @Test
    fun `7 人发牌与男爵修正、恶魔伪装与酒鬼伪装身份合法`() {
        val roster = (1..7).map { ClocktowerSeatProfile("f$it", "P$it", isHuman = it == 1) }
        val dealt = ClocktowerSetupRules.deal(roster, Random(42))
        assertEquals(7, dealt.players.size)
        assertEquals(1, dealt.players.count { it.effectiveRole == ClocktowerRole.IMP })
        val inPlayTrue = dealt.players.map { it.trueRole }.toSet()
        dealt.demonBluffs.forEach { bluff ->
            assertFalse("伪装角色不能与在场真角色重复", bluff in inPlayTrue)
            assertFalse("伪装角色必须是善良阵营", bluff.team.isEvil)
        }
        val drunk = dealt.players.firstOrNull { it.trueRole == ClocktowerRole.DRUNK }
        if (drunk != null) {
            assertEquals(ClocktowerTeam.TOWNSFOLK, drunk.apparentRole.team)
            val prompt = ClocktowerPrompt.buildSystemPrompt(ClocktowerGame(players = dealt.players), drunk.seat)
            assertTrue("酒鬼只能见到伪装镇民名称", prompt.contains(drunk.apparentRole.zhName))
            assertFalse("酒鬼个人系统提示绝不能明说他是酒鬼", prompt.contains("你的身份：【酒鬼"))
        }
    }

    @Test
    fun `僧侣保护、清醒士兵免疫及投毒失效均按规则结算`() {
        val game = ClocktowerGame(
            players = samplePlayers(
                listOf(
                    ClocktowerRole.MONK,
                    ClocktowerRole.SOLDIER,
                    ClocktowerRole.EMPATH,
                    ClocktowerRole.POISONER,
                    ClocktowerRole.IMP,
                ),
            ),
        )
        // 1. 僧侣保护 3 号，小恶魔刀 3 号 -> 平安无事
        val protectedGame = game.applyMonkProtect(1, 3)
        val resProtected = protectedGame.resolveImpKill(3, Random(1))
        assertNull(resProtected.diedSeat)

        // 2. 清醒士兵免疫小恶魔击杀
        val resSoldier = game.resolveImpKill(2, Random(1))
        assertNull(resSoldier.diedSeat)

        // 3. 投毒者毒了士兵，小恶魔刀士兵 -> 士兵倒下
        val poisonedSoldierGame = game.applyPoison(2)
        val resPoisonedSoldier = poisonedSoldierGame.resolveImpKill(2, Random(1))
        assertEquals(2, resPoisonedSoldier.diedSeat)
        assertFalse(resPoisonedSoldier.game.player(2).alive)
    }

    @Test
    fun `小恶魔夜间自杀会传位给存活爪牙并发送密信`() {
        val game = ClocktowerGame(
            players = samplePlayers(
                listOf(
                    ClocktowerRole.EMPATH,
                    ClocktowerRole.CHEF,
                    ClocktowerRole.SLAYER,
                    ClocktowerRole.POISONER,
                    ClocktowerRole.IMP,
                ),
            ),
        )
        val outcome = game.resolveImpKill(5, Random(1))
        assertEquals(5, outcome.diedSeat)
        assertEquals(4, outcome.impPassSeat)
        assertFalse(outcome.game.isFinished)
        assertEquals(ClocktowerRole.IMP, outcome.game.player(4).effectiveRole)
        assertTrue(outcome.game.storyHints[4].orEmpty().any { it.contains("小恶魔") })
    }

    @Test
    fun `红唇女郎在 5 人及以上恶魔被处决时继承恶魔；不足 5 人则善良直接胜`() {
        val fivePlayers = ClocktowerGame(
            players = samplePlayers(
                listOf(
                    ClocktowerRole.EMPATH,
                    ClocktowerRole.CHEF,
                    ClocktowerRole.SLAYER,
                    ClocktowerRole.SCARLET_WOMAN,
                    ClocktowerRole.IMP,
                ),
            ),
            onTheBlockSeat = 5,
            onTheBlockVotes = 3,
        )
        val next = fivePlayers.settleDuskAndAdvanceNight()
        assertFalse("5人局应由红唇女郎接位继续", next.isFinished)
        assertNull("黄昏处决完毕入夜后待处决席应清空", next.onTheBlockSeat)
        assertEquals(ClocktowerRole.IMP, next.player(4).effectiveRole)

        val fourPlayers = fivePlayers.copy(
            players = fivePlayers.players.map { if (it.seat == 1) it.copy(alive = false) else it },
        )
        val ended = fourPlayers.settleDuskAndAdvanceNight()
        assertTrue("4人存活时恶魔被处决，红唇不继承，善良胜利", ended.isFinished)
        assertEquals(ClocktowerWinner.GOOD, ended.winner)
    }

    @Test
    fun `圣徒被处决邪恶立刻获胜；仅剩 3 人无人处决且市长清醒则善良获胜`() {
        val saintGame = ClocktowerGame(
            players = samplePlayers(
                listOf(
                    ClocktowerRole.SAINT,
                    ClocktowerRole.MAYOR,
                    ClocktowerRole.CHEF,
                    ClocktowerRole.POISONER,
                    ClocktowerRole.IMP,
                ),
            ),
            onTheBlockSeat = 1,
            onTheBlockVotes = 3,
        )
        val saintRes = saintGame.settleDuskAndAdvanceNight()
        assertTrue(saintRes.isFinished)
        assertEquals(ClocktowerWinner.EVIL, saintRes.winner)

        val mayorThree = saintGame.copy(
            onTheBlockSeat = null,
            onTheBlockVotes = 0,
            players = saintGame.players.map {
                if (it.seat == 1 || it.seat == 4) it.copy(alive = false) else it
            },
        )
        val mayorRes = mayorThree.settleDuskAndAdvanceNight()
        assertTrue(mayorRes.isFinished)
        assertEquals(ClocktowerWinner.GOOD, mayorRes.winner)
    }

    @Test
    fun `贞洁者首次被镇民提名立即处决提名者`() {
        val game = ClocktowerGame(
            players = samplePlayers(
                listOf(
                    ClocktowerRole.CHEF,
                    ClocktowerRole.VIRGIN,
                    ClocktowerRole.BUTLER,
                    ClocktowerRole.POISONER,
                    ClocktowerRole.IMP,
                ),
            ),
        )
        // 外来者提名贞洁者 -> 不触发，但消耗能力
        val nom1 = game.beginNomination(3, 2, Random(1))
        assertNull(nom1.virginExecutedNominator)
        assertTrue(nom1.game.player(2).virginUsed)

        // 镇民首次提名未触发过的贞洁者 -> 立即处决提名者
        val nom2 = game.beginNomination(1, 2, Random(1))
        assertEquals(1, nom2.virginExecutedNominator)
        assertFalse(nom2.game.player(1).alive)
        assertTrue(nom2.game.executedToday)
        assertNull(nom2.game.onTheBlockSeat)
    }

    @Test
    fun `处决投票平票清零待处决席，且亡灵幽灵票消耗后不可再用`() {
        val base = ClocktowerGame(
            players = samplePlayers(
                listOf(
                    ClocktowerRole.CHEF,
                    ClocktowerRole.EMPATH,
                    ClocktowerRole.SLAYER,
                    ClocktowerRole.POISONER,
                    ClocktowerRole.IMP,
                ),
            ).map { if (it.seat == 1) it.copy(alive = false) else it },
        )
        // 存活 4 人 -> 需 2 票
        assertEquals(2, base.requiredVotesToExecute)

        // 第1轮提名 4 号：1号(死)投赞成 + 2号投赞成 = 2票 -> 4号上处决席，1号幽灵票消耗
        val after1 = base.resolveNominationVote(2, 4, listOf(1, 2))
        assertEquals(4, after1.onTheBlockSeat)
        assertEquals(2, after1.onTheBlockVotes)
        assertTrue(after1.player(1).ghostVoteUsed)
        assertFalse(after1.player(1).canVote)

        // 第2轮提名 5 号：2票平票 -> 待处决席清零为 null
        val after2 = after1.resolveNominationVote(3, 5, listOf(2, 3))
        assertNull(after2.onTheBlockSeat)
        assertEquals(2, after2.onTheBlockVotes)
    }

    @Test
    fun `virgin execution with 3 alive does not trigger mayor win or say nobody executed`() {
        val players = samplePlayers(
            listOf(
                ClocktowerRole.WASHERWOMAN,
                ClocktowerRole.VIRGIN,
                ClocktowerRole.MAYOR,
                ClocktowerRole.IMP,
                ClocktowerRole.POISONER,
            ),
        ).map { if (it.seat == 5) it.copy(alive = false) else it }
        val game = ClocktowerGame(
            day = 1,
            phase = ClocktowerPhase.DAY_NOMINATION,
            players = players,
        )

        val nom = game.beginNomination(1, 2, Random(1))
        assertEquals(1, nom.virginExecutedNominator)
        assertTrue(nom.game.executedToday)
        assertEquals(3, nom.game.alivePlayers.size)

        val settled = nom.game.settleDuskAndAdvanceNight()
        assertFalse("贞洁者已触发处决，不应误判镇长胜利", settled.isFinished)
        assertEquals(ClocktowerPhase.OTHER_NIGHT, settled.phase)
        assertEquals(2, settled.day)
        assertFalse(settled.publicHistory.lastOrNull().orEmpty().contains("无人被处决"))
    }

    @Test
    fun `imp killing poisoner clears poison immediately in the same night`() {
        val players = samplePlayers(
            listOf(
                ClocktowerRole.EMPATH,
                ClocktowerRole.POISONER,
                ClocktowerRole.IMP,
                ClocktowerRole.CHEF,
                ClocktowerRole.WASHERWOMAN,
            ),
        ).map { if (it.seat == 1) it.copy(poisoned = true) else it }
        val game = ClocktowerGame(
            day = 2,
            phase = ClocktowerPhase.OTHER_NIGHT,
            players = players,
            poisonedSeat = 1,
        )

        val afterKill = game.resolveImpKill(2)
        assertFalse(afterKill.game.player(2).alive)
        assertNull("投毒者死后中毒状态应立即解除", afterKill.game.poisonedSeat)
        assertFalse(afterKill.game.player(1).poisoned)

        // 同一夜后行动的共情者应读到真实信息：2号已死，左右活邻座为5号(善良)与3号(小恶魔)=1
        val empathHint = afterKill.game.computeNightInfo(seat = 1, random = Random(1))
        assertTrue("共情者应醒酒并读到准确数字 1: $empathHint", empathHint.contains("1"))
    }

    @Test
    fun `system prompt provides rules without dictating play strategy`() {
        val players = samplePlayers(
            listOf(
                ClocktowerRole.WASHERWOMAN,
                ClocktowerRole.EMPATH,
                ClocktowerRole.POISONER,
                ClocktowerRole.IMP,
                ClocktowerRole.SOLDIER,
            ),
        )
        val game = ClocktowerGame(
            players = players,
            demonBluffs = listOf(ClocktowerRole.CHEF, ClocktowerRole.SLAYER, ClocktowerRole.MAYOR),
        )
        val evilPrompt = ClocktowerPrompt.buildSystemPrompt(game, seat = 3)
        assertTrue(evilPrompt.contains("4号(小恶魔)"))
        assertTrue(evilPrompt.contains("厨师"))
        assertFalse("不应强加保密硬规限制自由发挥", evilPrompt.contains("策略与保密硬规"))
        assertFalse("不应限制发言形式", evilPrompt.contains("严禁以任何形式"))

        val goodPrompt = ClocktowerPrompt.buildSystemPrompt(game, seat = 1)
        assertTrue(goodPrompt.contains("干扰机制"))
        assertFalse("不应写死善良阵营打法", goodPrompt.contains("善良阵营策略"))
    }

    @Test
    fun `system prompt omits persona block when personaPrompt is null`() {
        val players = samplePlayers(
            listOf(
                ClocktowerRole.WASHERWOMAN,
                ClocktowerRole.EMPATH,
                ClocktowerRole.POISONER,
                ClocktowerRole.IMP,
                ClocktowerRole.SOLDIER,
            ),
        )
        val game = ClocktowerGame(players = players)
        val withPersona = ClocktowerPrompt.buildSystemPrompt(
            game = game,
            seat = 1,
            personaPrompt = "毒舌程序员，说话简洁直接",
        )
        assertTrue(withPersona.contains("【你的性格与说话风格】"))
        assertTrue(withPersona.contains("毒舌程序员"))

        val withoutPersona = ClocktowerPrompt.buildSystemPrompt(
            game = game,
            seat = 1,
            personaPrompt = null,
        )
        assertFalse(withoutPersona.contains("【你的性格与说话风格】"))
        assertFalse(withoutPersona.contains("毒舌程序员"))
    }

    @Test
    fun `system prompt explicitly states faction win and loss targets for good and evil`() {
        val players = samplePlayers(
            listOf(
                ClocktowerRole.WASHERWOMAN,
                ClocktowerRole.SAINT,
                ClocktowerRole.SCARLET_WOMAN,
                ClocktowerRole.IMP,
                ClocktowerRole.MAYOR,
            ),
        )
        val game = ClocktowerGame(players = players)
        val goodPrompt = ClocktowerPrompt.buildSystemPrompt(game, seat = 1)
        assertTrue(goodPrompt.contains("【你的阵营胜负目标】"))
        assertTrue(goodPrompt.contains("你代表【善良阵营】作战"))
        assertTrue(goodPrompt.contains("处决【圣徒】"))

        val evilPrompt = ClocktowerPrompt.buildSystemPrompt(game, seat = 3)
        assertTrue(evilPrompt.contains("【你的阵营胜负目标】"))
        assertTrue(evilPrompt.contains("你代表【邪恶阵营】作战"))
        assertTrue(evilPrompt.contains("不超过 2 人"))
    }

    @Test
    fun `说书人自定义分配校验含男爵调整外来者名额且拒绝重复角色`() {
        val dupCheck = ClocktowerSetupRules.validateManualDistribution(
            listOf(
                ClocktowerRole.EMPATH,
                ClocktowerRole.EMPATH,
                ClocktowerRole.CHEF,
                ClocktowerRole.POISONER,
                ClocktowerRole.IMP,
            ),
        )
        assertFalse(dupCheck.valid)

        // 5人标准为 3镇民/0外来/1爪牙/1恶魔；选男爵后自动调平为 1镇民/2外来/1爪牙/1恶魔
        val baronOk = ClocktowerSetupRules.validateManualDistribution(
            listOf(
                ClocktowerRole.FORTUNE_TELLER,
                ClocktowerRole.DRUNK,
                ClocktowerRole.RECLUSE,
                ClocktowerRole.BARON,
                ClocktowerRole.IMP,
            ),
        )
        assertTrue(baronOk.error ?: "unexpected invalid", baronOk.valid)
        assertEquals(1, baronOk.expectedDistribution.townsfolk)
        assertEquals(2, baronOk.expectedDistribution.outsiders)
    }

    @Test
    fun `说书人手动发牌保留指定酒鬼假身份与占卜师宿敌且恶魔伪装不撞酒鬼`() {
        val roster = (1..6).map { i ->
            ClocktowerSeatProfile(friendId = "f$i", name = "P$i", isHuman = false)
        }
        val roleMap = mapOf(
            1 to ClocktowerRole.FORTUNE_TELLER,
            2 to ClocktowerRole.CHEF,
            3 to ClocktowerRole.EMPATH,
            4 to ClocktowerRole.DRUNK,
            5 to ClocktowerRole.POISONER,
            6 to ClocktowerRole.IMP,
        )
        val dealt = ClocktowerSetupRules.dealManual(
            roster = roster,
            rolesBySeat = roleMap,
            drunkApparentRole = ClocktowerRole.WASHERWOMAN,
            explicitRedHerringSeat = 2,
            random = Random(42),
        )
        assertEquals(6, dealt.players.size)
        assertTrue(dealt.players.none { it.isHuman })
        assertEquals(ClocktowerRole.DRUNK, dealt.players[3].trueRole)
        assertEquals(ClocktowerRole.WASHERWOMAN, dealt.players[3].apparentRole)
        assertEquals(2, dealt.redHerringSeat)
        assertEquals(3, dealt.demonBluffs.size)
        assertFalse(ClocktowerRole.WASHERWOMAN in dealt.demonBluffs)
    }

    @Test
    fun `已死亡的圣徒和贞洁者被再次提名或再次处决时不触发存活技能`() {
        val deadPlayers = samplePlayers(
            listOf(
                ClocktowerRole.CHEF,
                ClocktowerRole.SAINT,
                ClocktowerRole.VIRGIN,
                ClocktowerRole.POISONER,
                ClocktowerRole.IMP,
            ),
        ).map { p ->
            if (p.seat == 2 || p.seat == 3) p.copy(alive = false) else p
        }
        val base = ClocktowerGame(day = 2, phase = ClocktowerPhase.DAY_NOMINATION, players = deadPlayers)

        // 镇民提名已死亡的贞洁者，不会触发立即处决
        val nomDeadVirgin = base.beginNomination(1, 3, Random(1))
        assertNull(nomDeadVirgin.virginExecutedNominator)
        assertTrue(nomDeadVirgin.game.player(1).alive)

        // 对已死亡圣徒投票上台并在黄昏再次处决，不触发圣徒败局技能，但仍记录处决给送葬者
        val execDeadSaint = nomDeadVirgin.game.copy(onTheBlockSeat = 2, onTheBlockVotes = 2)
            .settleDuskAndAdvanceNight()
        assertFalse("已死亡圣徒被再次处决不应直接判邪恶胜", execDeadSaint.isFinished)
        assertEquals(2, execDeadSaint.lastExecutedSeat)
        assertEquals(ClocktowerRole.SAINT, execDeadSaint.lastExecutedRole)
        assertTrue(execDeadSaint.publicHistory.any { it.contains("再次处决") })
    }

    @Test
    fun `四大经典剧本均可正确发牌且角色池与外来者人数修正符合官方规则`() {
        val roster7 = (1..7).map { i -> ClocktowerSeatProfile("f$i", "P$i", isHuman = i == 1) }
        for (script in ClocktowerScript.entries) {
            val pool = ClocktowerSetupRules.rolesFor(script)
            val expectedSize = if (script == ClocktowerScript.TROUBLE_BREWING) 22 else 25
            assertEquals("剧本 ${script.zhName} 角色数应正确", expectedSize, pool.size)

            val dealt = ClocktowerSetupRules.deal(roster7, Random(2026 + script.ordinal), script = script)
            assertEquals(7, dealt.players.size)
            assertEquals(1, dealt.players.count { it.isDemon })
            assertEquals(7, dealt.players.map { it.trueRole }.distinct().size)
            assertTrue("所有分配角色均应属于剧本 ${script.zhName}", dealt.players.all { it.trueRole in pool })
            assertTrue("伪装应全部属于剧本 ${script.zhName}", dealt.demonBluffs.all { it in pool })
        }

        // 梦陨春宵强制方古时，5 人局应由 0 外来者变为 1 外来者
        val roster5 = (1..5).map { i -> ClocktowerSeatProfile("f$i", "P$i", isHuman = i == 1) }
        val fangGuDealt = ClocktowerSetupRules.deal(
            roster5, Random(99), forcedHumanRole = ClocktowerRole.FANG_GU, script = ClocktowerScript.SECTS_AND_VIOLETS,
        )
        assertEquals(1, fangGuDealt.players.count { it.trueRole.team == ClocktowerTeam.OUTSIDER })

        // 亡骨魔强制 6 人局时，应由 1 外来者变为 0 外来者
        val roster6 = (1..6).map { i -> ClocktowerSeatProfile("f$i", "P$i", isHuman = i == 1) }
        val vigorDealt = ClocktowerSetupRules.deal(
            roster6, Random(99), forcedHumanRole = ClocktowerRole.VIGORMORTIS, script = ClocktowerScript.SECTS_AND_VIOLETS,
        )
        assertEquals(0, vigorDealt.players.count { it.trueRole.team == ClocktowerTeam.OUTSIDER })
    }

    @Test
    fun `黯月初升与梦陨春宵核心机制_僵怖假死与涡流无人处决即邪恶胜与方古跳外来者`() {
        // 1. 僵怖首次死亡呈假死，不结束对局；第二次处决才真死
        val zomPlayers = samplePlayers(
            listOf(
                ClocktowerRole.GRANDMOTHER,
                ClocktowerRole.SAILOR,
                ClocktowerRole.FOOL,
                ClocktowerRole.DEVILS_ADVOCATE,
                ClocktowerRole.ZOMBUUL,
            ),
        )
        val zomGame = ClocktowerGame(
            players = zomPlayers,
            script = ClocktowerScript.BAD_MOON_RISING,
            onTheBlockSeat = 5,
            onTheBlockVotes = 3,
        )
        val afterFirstExec = zomGame.settleDuskAndAdvanceNight(Random(1))
        assertFalse("僵怖第一次处决应假死继续", afterFirstExec.isFinished)
        assertFalse(afterFirstExec.player(5).alive)
        assertTrue(afterFirstExec.player(5).zombuulPseudoDead)

        // 2. 涡流在场时：镇民必然获得虚假共情数，且白天无人处决邪恶直接获胜
        val vortoxPlayers = samplePlayers(
            listOf(
                ClocktowerRole.EMPATH, // 左右邻 5(VORTEX) 和 2(CLOCKMAKER) -> 真实是1邪恶，涡流应改报非1
                ClocktowerRole.CLOCKMAKER,
                ClocktowerRole.ORACLE,
                ClocktowerRole.WITCH,
                ClocktowerRole.VORTEX,
            ),
        )
        val vortoxGame = ClocktowerGame(
            players = vortoxPlayers,
            script = ClocktowerScript.SECTS_AND_VIOLETS,
        )
        val empathMsg = vortoxGame.computeNightInfo(1, random = Random(3))
        assertFalse("涡流下共情者真实值 1 不应被如实报出：$empathMsg", empathMsg.contains("有 1 人是邪恶"))
        val vortoxNoExec = vortoxGame.copy(onTheBlockSeat = null).settleDuskAndAdvanceNight(Random(3))
        assertTrue(vortoxNoExec.isFinished)
        assertEquals(ClocktowerWinner.EVIL, vortoxNoExec.winner)

        // 3. 方古首次击杀外来者改为宿主转换
        val fangPlayers = samplePlayers(
            listOf(
                ClocktowerRole.CLOCKMAKER,
                ClocktowerRole.DREAMER,
                ClocktowerRole.MUTANT,
                ClocktowerRole.WITCH,
                ClocktowerRole.FANG_GU,
            ),
        )
        val fgGame = ClocktowerGame(players = fangPlayers, script = ClocktowerScript.SECTS_AND_VIOLETS)
        val fgOutcome = fgGame.resolveDemonNightKills(listOf(3), Random(5))
        assertEquals(3, fgOutcome.fangGuJumpSeat)
        assertFalse(fgOutcome.game.isFinished)
        assertFalse(fgOutcome.game.player(5).alive)
        assertEquals(ClocktowerRole.FANG_GU, fgOutcome.game.player(3).effectiveRole)
        assertTrue(fgOutcome.game.player(3).isEvil)
    }

    @Test
    fun `需说书人裁定的角色与剧本识别正确`() {
        assertFalse(ClocktowerSetupRules.requiresStorytellerFor(ClocktowerScript.TROUBLE_BREWING))
        assertFalse(ClocktowerSetupRules.requiresStorytellerFor(ClocktowerScript.ALL_STARS))
        assertTrue(ClocktowerSetupRules.requiresStorytellerFor(ClocktowerScript.BAD_MOON_RISING))
        assertTrue(ClocktowerSetupRules.requiresStorytellerFor(ClocktowerScript.SECTS_AND_VIOLETS))

        assertEquals(
            setOf(ClocktowerRole.GOSSIP),
            ClocktowerSetupRules.storytellerRequiredRolesFor(ClocktowerScript.BAD_MOON_RISING).toSet(),
        )
        assertEquals(
            setOf(
                ClocktowerRole.SAVANT,
                ClocktowerRole.ARTIST,
                ClocktowerRole.MUTANT,
                ClocktowerRole.CERENOVUS,
                ClocktowerRole.PIT_HAG,
            ),
            ClocktowerSetupRules.storytellerRequiredRolesFor(ClocktowerScript.SECTS_AND_VIOLETS).toSet(),
        )
    }

    @Test
    fun `黎明重置僵怖与教父标记_士兵与僧侣只防恶魔击杀_月之子与理发师保留阵营正确`() {
        // 1. 夜晚哪怕有外来者死亡，黎明入昼时 nobodyDiedToday 必为 true（白天尚无人死亡），outsiderDiedToday 必为 false
        val bmrPlayers = samplePlayers(
            listOf(
                ClocktowerRole.SOLDIER,
                ClocktowerRole.MONK,
                ClocktowerRole.MOONCHILD,
                ClocktowerRole.GODFATHER,
                ClocktowerRole.ZOMBUUL,
            ),
        )
        val nightKillOut = ClocktowerGame(players = bmrPlayers, script = ClocktowerScript.BAD_MOON_RISING)
            .resolveSingleNightKill(3, killerSeat = 5, byDemon = true, random = Random(1))
        val dawn = nightKillOut.game.enterDawn(nightKillOut.diedSeats)
        assertTrue("新的一天刚开始，nobodyDiedToday 应重置为 true（不影响僵怖）", dawn.nobodyDiedToday)
        assertFalse("昨夜外来者死亡不应触发今晚教父白天外来者死亡标记", dawn.outsiderDiedToday)

        // 2. 月之子死亡后指定 1 号（善良），当晚月之子击杀可绕过士兵免死（仅限恶魔攻击免死）
        val afterMoonPick = dawn.applyMoonchildPick(moonchildSeat = 3, targetSeat = 1)
        val mcNight = afterMoonPick.resolveMoonchildNightKill(Random(1))
        assertEquals(listOf(1), mcNight.diedSeats)
        assertFalse("士兵不能免疫月之子等非恶魔夜间死亡", mcNight.game.player(1).alive)

        // 3. 理发师互换镇民与恶魔时，各自保持原有的善良/邪恶阵营
        val swapPlayers = samplePlayers(
            listOf(
                ClocktowerRole.CHEF,
                ClocktowerRole.EMPATH,
                ClocktowerRole.BARBER,
                ClocktowerRole.POISONER,
                ClocktowerRole.IMP,
            ),
        )
        val swapped = ClocktowerGame(players = swapPlayers).applyBarberSwap(1, 5)
        assertEquals(ClocktowerRole.IMP, swapped.player(1).effectiveRole)
        assertFalse("原善良玩家互换后仍为善良阵营", swapped.player(1).isEvil)
        assertEquals(ClocktowerRole.CHEF, swapped.player(5).effectiveRole)
        assertTrue("原邪恶恶魔互换后仍为邪恶阵营", swapped.player(5).isEvil)
    }

    @Test
    fun `最后一天与票数锁定判定_确定无人可获更多处决票时立即锁定结算`() {
        // 5人局死2人进入最后一天（3人存活：1, 2, 5；3, 4已死且幽灵票已用完 -> 最大可投票数 3）
        val finalDayPlayers = samplePlayers(
            listOf(
                ClocktowerRole.CHEF,
                ClocktowerRole.EMPATH,
                ClocktowerRole.SOLDIER,
                ClocktowerRole.POISONER,
                ClocktowerRole.IMP,
            ),
        ).map { p ->
            when (p.seat) {
                3, 4 -> p.copy(alive = false, ghostVoteUsed = true)
                else -> p
            }
        }
        val baseFinal = ClocktowerGame(day = 3, phase = ClocktowerPhase.DAY_NOMINATION, players = finalDayPlayers)
        assertEquals(3, baseFinal.aliveCount)
        assertEquals(3, baseFinal.maxPossibleVoteCount)
        assertFalse("无人上台前不应锁定", baseFinal.isExecutionOutcomeLocked())

        // 2票暂列处决席时，场上还有3票可投，不能锁定
        val twoVotes = baseFinal.copy(onTheBlockSeat = 5, onTheBlockVotes = 2)
        assertFalse("仍有玩家可能凑出 3 票反超，不应提前锁定", twoVotes.isExecutionOutcomeLocked())

        // 3票暂列处决席时，最后一天不可能有人获得 >3 票，直接锁定
        val threeVotes = baseFinal.copy(onTheBlockSeat = 5, onTheBlockVotes = 3)
        assertTrue("最后一天已拿到最大可投票数 3 票，应判定锁定直接结算", threeVotes.isExecutionOutcomeLocked())

        // 非最后一天（5人存活且1名死人幽灵票未用）仅在 剩余可投票数 < 当前最高票 时锁定
        val midGamePlayers = samplePlayers(
            listOf(
                ClocktowerRole.CHEF,
                ClocktowerRole.EMPATH,
                ClocktowerRole.SOLDIER,
                ClocktowerRole.POISONER,
                ClocktowerRole.IMP,
            ),
        )
        val fiveAlive = ClocktowerGame(day = 1, players = midGamePlayers, onTheBlockSeat = 5, onTheBlockVotes = 5)
        assertFalse("非最后一天 5 票 == 5 可投票数仍存在平票清零可能，不锁定", fiveAlive.isExecutionOutcomeLocked())
    }

    @Test
    fun `不启用说书人时不会发出需说书人裁定角色且强制选用此类角色必抛异常`() {
        val random = Random(2026)
        for (script in listOf(ClocktowerScript.BAD_MOON_RISING, ClocktowerScript.SECTS_AND_VIOLETS)) {
            for (count in 5..12) {
                val roster = (1..count).map { ClocktowerSeatProfile("f$it", "P$it", isHuman = it == 1) }
                repeat(10) {
                    val dealt = ClocktowerSetupRules.deal(
                        roster = roster,
                        random = random,
                        script = script,
                        allowStorytellerRoles = false,
                    )
                    assertTrue(
                        "${script.name} $count 人局未启用说书人时不应出现 requiresStoryteller 角色",
                        dealt.players.none { it.trueRole.requiresStoryteller || it.effectiveRole.requiresStoryteller },
                    )
                    assertTrue(
                        "${script.name} $count 人局未启用说书人时伪装身份不应出现 requiresStoryteller 角色",
                        dealt.players.none { it.apparentRole.requiresStoryteller },
                    )
                    assertTrue(
                        "${script.name} $count 人局未启用说书人时恶魔虚张声势不应出现 requiresStoryteller 角色",
                        dealt.demonBluffs.none { it.requiresStoryteller },
                    )
                }
            }
        }

        val roster8 = (1..8).map { ClocktowerSeatProfile("f$it", "P$it", isHuman = it == 1) }
        var rejected = false
        try {
            ClocktowerSetupRules.deal(
                roster = roster8,
                random = Random(42),
                forcedHumanRole = ClocktowerRole.CERENOVUS,
                script = ClocktowerScript.SECTS_AND_VIOLETS,
                allowStorytellerRoles = false,
            )
        } catch (_: IllegalArgumentException) {
            rejected = true
        }
        assertTrue("未启用说书人时强制选择洗脑师必须抛出 IllegalArgumentException", rejected)

        val allowed = ClocktowerSetupRules.deal(
            roster = roster8,
            random = Random(42),
            forcedHumanRole = ClocktowerRole.CERENOVUS,
            script = ClocktowerScript.SECTS_AND_VIOLETS,
            allowStorytellerRoles = true,
        )
        assertEquals(ClocktowerRole.CERENOVUS, allowed.players.first { it.isHuman }.trueRole)
    }

    @Test
    fun `玩家可选角色包含全部剧本角色且每个非说书人角色均可作为自选身份开局`() {
        val roster5 = (1..5).map { ClocktowerSeatProfile("f$it", "P$it", isHuman = it == 1) }
        val roster8 = (1..8).map { ClocktowerSeatProfile("f$it", "P$it", isHuman = it == 1) }
        for (script in ClocktowerScript.entries) {
            val scriptRoles = ClocktowerSetupRules.rolesFor(script)
            val prefs = ClocktowerSetupRules.rolePreferencesFor(script)
            assertEquals("RANDOM", prefs.first().first)
            assertEquals(
                scriptRoles.map { it.name }.toSet(),
                prefs.drop(1).map { it.first }.toSet(),
            )
            scriptRoles.filterNot { it.requiresStoryteller }.forEach { forcedRole ->
                for (roster in listOf(roster5, roster8)) {
                    val dealt = ClocktowerSetupRules.deal(
                        roster = roster,
                        random = Random(99),
                        forcedHumanRole = forcedRole,
                        script = script,
                        allowStorytellerRoles = false,
                    )
                    assertEquals(roster.size, dealt.players.size)
                    assertEquals(forcedRole, dealt.players.first { it.isHuman }.trueRole)
                    assertEquals(roster.size, dealt.players.map { it.trueRole }.toSet().size)
                }
            }
        }
    }

    @Test
    fun `带锁定席位的随机配平仅重排未锁定角色并自动保持合法阵营配置`() {
        val roster7 = (1..7).map { ClocktowerSeatProfile("f$it", "P$it", isHuman = false) }
        val locks7 = mapOf(
            2 to ClocktowerRole.SAINT,
            5 to ClocktowerRole.IMP,
        )
        val rng = Random(2027)
        val seenUnlockedRoles = mutableSetOf<ClocktowerRole>()
        repeat(8) {
            val dealt = ClocktowerSetupRules.dealWithLocks(
                roster = roster7,
                lockedRolesBySeat = locks7,
                random = rng,
                script = ClocktowerScript.TROUBLE_BREWING,
                allowStorytellerRoles = true,
            )
            assertEquals(ClocktowerRole.SAINT, dealt.players.first { it.seat == 2 }.trueRole)
            assertEquals(ClocktowerRole.IMP, dealt.players.first { it.seat == 5 }.trueRole)
            val roles = dealt.players.map { it.trueRole }
            assertEquals(7, roles.toSet().size)
            assertTrue(
                "锁定圣徒的 7 人暗流局应自动补男爵等以符合配比",
                ClocktowerSetupRules.validateManualDistribution(roles, ClocktowerScript.TROUBLE_BREWING).valid,
            )
            seenUnlockedRoles += dealt.players.filter { it.seat !in locks7 }.map { it.trueRole }
        }
        assertTrue("未锁定席位在多次随机下应发生变化", seenUnlockedRoles.size > 5)

        val roster8 = (1..8).map { ClocktowerSeatProfile("f$it", "P$it", isHuman = false) }
        val locksSnv = mapOf(
            1 to ClocktowerRole.CERENOVUS,
            4 to ClocktowerRole.FANG_GU,
        )
        repeat(6) {
            val dealt = ClocktowerSetupRules.dealWithLocks(
                roster = roster8,
                lockedRolesBySeat = locksSnv,
                random = rng,
                script = ClocktowerScript.SECTS_AND_VIOLETS,
                allowStorytellerRoles = true,
            )
            assertEquals(ClocktowerRole.CERENOVUS, dealt.players.first { it.seat == 1 }.trueRole)
            assertEquals(ClocktowerRole.FANG_GU, dealt.players.first { it.seat == 4 }.trueRole)
            val roles = dealt.players.map { it.trueRole }
            assertTrue(ClocktowerSetupRules.validateManualDistribution(roles, ClocktowerScript.SECTS_AND_VIOLETS).valid)
        }

        // 全锁定且存在双恶魔等非标组合时也不应崩溃，并严格保留已锁定席位
        val allLockedOdd = (1..5).associateWith { idx ->
            listOf(
                ClocktowerRole.IMP,
                ClocktowerRole.NO_DASHII,
                ClocktowerRole.FORTUNE_TELLER,
                ClocktowerRole.MONK,
                ClocktowerRole.POISONER,
            )[idx - 1]
        }
        val oddDealt = ClocktowerSetupRules.dealWithLocks(
            roster = (1..5).map { ClocktowerSeatProfile("f$it", "P$it", isHuman = false) },
            lockedRolesBySeat = allLockedOdd,
            random = rng,
            script = ClocktowerScript.ALL_STARS,
            allowStorytellerRoles = true,
        )
        allLockedOdd.forEach { (seat, expectedRole) ->
            assertEquals(expectedRole, oddDealt.players.first { it.seat == seat }.trueRole)
        }
    }

    @Test
    fun `说书人手动发牌可同时指定酒鬼与疯子的伪装身份`() {
        val roster = (1..6).map { ClocktowerSeatProfile("f$it", "P$it", isHuman = false) }
        // ALL_STARS 6 人局含方古 (+1 外来者 => 2T/2O/1M/1D)：同时包含酒鬼与疯子
        val rolesFangGu6 = mapOf(
            1 to ClocktowerRole.GRANDMOTHER,
            2 to ClocktowerRole.GAMBLER,
            3 to ClocktowerRole.DRUNK,
            4 to ClocktowerRole.LUNATIC,
            5 to ClocktowerRole.POISONER,
            6 to ClocktowerRole.FANG_GU,
        )
        val dealt = ClocktowerSetupRules.dealManual(
            roster = roster,
            rolesBySeat = rolesFangGu6,
            drunkApparentRole = ClocktowerRole.CHAMBERMAID,
            lunaticApparentRole = ClocktowerRole.PUKKA,
            explicitGrandmotherChildSeat = 2,
            random = Random(42),
            script = ClocktowerScript.ALL_STARS,
        )
        val drunk = dealt.players.first { it.seat == 3 }
        val lunatic = dealt.players.first { it.seat == 4 }
        assertEquals(ClocktowerRole.DRUNK, drunk.trueRole)
        assertEquals(ClocktowerRole.CHAMBERMAID, drunk.apparentRole)
        assertEquals(ClocktowerRole.LUNATIC, lunatic.trueRole)
        assertEquals(ClocktowerRole.PUKKA, lunatic.apparentRole)
        assertEquals(2, dealt.grandmotherChildSeat)
    }

    @Test
    fun `说书人可精确指定双子_水手与旅店老板醉酒_市长转移及心上人醉酒目标`() {
        val roster5 = (1..5).map { ClocktowerSeatProfile("f$it", "P$it", isHuman = false) }
        val twinRoles = mapOf(
            1 to ClocktowerRole.CLOCKMAKER,
            2 to ClocktowerRole.DREAMER,
            3 to ClocktowerRole.SEAMSTRESS,
            4 to ClocktowerRole.EVIL_TWIN,
            5 to ClocktowerRole.VORTEX,
        )
        val dealtTwin = ClocktowerSetupRules.dealManual(
            roster = roster5,
            rolesBySeat = twinRoles,
            explicitGoodTwinSeat = 2,
            random = Random(7),
            script = ClocktowerScript.SECTS_AND_VIOLETS,
        )
        assertEquals(4, dealtTwin.evilTwinSeat)
        assertEquals(2, dealtTwin.goodTwinSeat)

        // 水手 / 旅店老板醉酒指定
        val bmrPlayers = samplePlayers(
            listOf(
                ClocktowerRole.SAILOR,
                ClocktowerRole.INNKEEPER,
                ClocktowerRole.MAYOR,
                ClocktowerRole.SWEETHEART,
                ClocktowerRole.IMP,
            ),
        )
        val game = ClocktowerGame(players = bmrPlayers, script = ClocktowerScript.ALL_STARS)
        val (afterSailor, drunkSeat) = game.applySailorDrink(sailorSeat = 1, targetSeat = 3, explicitDrunkSeat = 3)
        assertEquals(3, drunkSeat)
        assertTrue(afterSailor.player(3).drunk)
        assertFalse(afterSailor.player(1).drunk)

        val afterInnkeeper = game.applyInnkeeper(actorSeat = 2, targetA = 3, targetB = 4, explicitDrunkSeat = 4)
        assertTrue(afterInnkeeper.player(3).protectedTonight)
        assertTrue(afterInnkeeper.player(4).protectedTonight)
        assertTrue(afterInnkeeper.player(4).drunk)
        assertFalse(afterInnkeeper.player(3).drunk)

        // 市长转移指定
        val bounceOutcome = game.resolveDemonNightKills(
            targets = listOf(3),
            random = Random(1),
            mayorBounceTargetOverride = mapOf(3 to 2),
        )
        assertEquals(listOf(2), bounceOutcome.diedSeats)
        assertTrue(bounceOutcome.game.player(3).alive)
        assertFalse(bounceOutcome.game.player(2).alive)

        // 心上人延后醉酒 + 说书人显式指定
        val deferOut = game.resolveDemonNightKills(
            targets = listOf(4),
            random = Random(1),
            deferSweetheartDrunk = true,
        )
        assertNull("deferSweetheartDrunk 时暂不随机醉酒", deferOut.game.sweetheartTriggeredSeat)
        assertTrue(deferOut.game.players.none { it.drunk })
        val afterSweetheart = deferOut.game.applySweetheartDrunk(1)
        assertEquals(1, afterSweetheart.sweetheartTriggeredSeat)
        assertTrue(afterSweetheart.player(1).drunk)
    }

    @Test
    fun `换人同步更新密信称呼且提示词保留早期夜间密信与假死及限次状态`() {
        val players = listOf(
            ClocktowerPlayer(1, "f1", "澜汐", trueRole = ClocktowerRole.MASTERMIND),
            ClocktowerPlayer(2, "f2", "涂涂", trueRole = ClocktowerRole.ZOMBUUL, alive = false, zombuulPseudoDead = true),
            ClocktowerPlayer(3, "f3", "墨玄", trueRole = ClocktowerRole.PROFESSOR, abilityUsed = true),
            ClocktowerPlayer(4, "f4", "月汐", trueRole = ClocktowerRole.LUNATIC, apparentRole = ClocktowerRole.ZOMBUUL),
            ClocktowerPlayer(5, "f5", "账本", trueRole = ClocktowerRole.PACIFIST),
        )
        val baseGame = ClocktowerGame(
            day = 5,
            phase = ClocktowerPhase.DAY_PUBLIC,
            players = players,
            script = ClocktowerScript.BAD_MOON_RISING,
            storyHints = mapOf(
                1 to listOf("【首夜·爪牙互认】你的恶魔是 2号「涂涂」。"),
                2 to listOf("【首夜·恶魔密信】你的爪牙队友是：1号「澜汐」(主谋)。此外，4号「月汐」是【疯子】。"),
            ),
        )
        val swappedGame = baseGame
            .swapSeatIdentity(seat = 1, friendId = "f1_new", name = "哈基米", avatarPath = null)
            .swapSeatIdentity(seat = 2, friendId = "f2_new", name = "大肥鱼", avatarPath = null)
            .swapSeatIdentity(seat = 5, friendId = "f1", name = "澜汐", avatarPath = null)

        assertEquals("【首夜·爪牙互认】你的恶魔是 2号「大肥鱼」。", swappedGame.storyHints[1]?.single())
        assertTrue(swappedGame.storyHints[2]?.single()?.contains("1号「哈基米」") == true)

        // 假死僵怖提示词明确包含假死状态
        val zombuulSys = com.feature.clocktower.prompt.ClocktowerPrompt.buildSystemPrompt(swappedGame, 2)
        assertTrue(zombuulSys.contains("首次假死状态") && zombuulSys.contains("真身仍在隐蔽存活"))

        // 教授已用一次技能时在系统提示中显式提醒
        val profSys = com.feature.clocktower.prompt.ClocktowerPrompt.buildSystemPrompt(swappedGame, 3)
        assertTrue(profSys.contains("每局限一次技能已消耗完毕"))

        // 超过 36 条历史后早期个人夜间密信仍固定保留在对话上下文中
        val earlySecret = com.feature.clocktower.engine.ClocktowerMessage(
            day = 3,
            phase = ClocktowerPhase.OTHER_NIGHT,
            seat = 3,
            kind = com.feature.clocktower.engine.ClocktowerMsgKind.NIGHT_SECRET,
            visibility = com.core.table.TableVisibility.Private(3),
            text = "【第 3 夜·教授】你指定了 4 号，未产生复活。",
        )
        val fillerPublic = (1..42).map { i ->
            com.feature.clocktower.engine.ClocktowerMessage(
                day = 4,
                phase = ClocktowerPhase.DAY_PUBLIC,
                seat = (i % 5) + 1,
                kind = com.feature.clocktower.engine.ClocktowerMsgKind.SPEECH,
                visibility = com.core.table.TableVisibility.Public,
                text = "第 $i 条公聊占位",
            )
        }
        val table = com.feature.clocktower.engine.ClocktowerTable(
            game = swappedGame,
            transcript = listOf(earlySecret) + fillerPublic,
        )
        val conv = com.feature.clocktower.prompt.ClocktowerPrompt.buildConversation(table, 3, "请发言")
        val promptText = conv.single().content
        assertTrue("早期夜间密信即使超出 36 条也应保留", promptText.contains("【第 3 夜·教授】你指定了 4 号，未产生复活。"))
        assertTrue("应包含最新公聊记录", promptText.contains("第 42 条公聊占位"))
    }

    @Test
    fun `吟游诗人处决爪牙后全员醉酒应保留过当晚并在次日黄昏后消退`() {
        val players = samplePlayers(
            listOf(
                ClocktowerRole.MINSTREL,
                ClocktowerRole.ASSASSIN,
                ClocktowerRole.EXORCIST,
                ClocktowerRole.GAMBLER,
                ClocktowerRole.PUKKA,
            ),
        )
        val game = ClocktowerGame(
            day = 1,
            phase = ClocktowerPhase.DUSK_EXECUTION,
            players = players,
            script = ClocktowerScript.BAD_MOON_RISING,
            onTheBlockSeat = 2,
            onTheBlockVotes = 3,
        )
        val night2 = game.settleDuskAndAdvanceNight(Random(1))
        assertEquals(ClocktowerPhase.OTHER_NIGHT, night2.phase)
        assertFalse("吟游诗人自身保持清醒", night2.player(1).drunk)
        assertTrue("吟游诗人能力应使其他玩家当晚及次日醉酒", night2.player(3).drunk)
        assertTrue(night2.player(5).drunk)

        val night3 = night2.copy(phase = ClocktowerPhase.DUSK_EXECUTION, onTheBlockSeat = null)
            .settleDuskAndAdvanceNight(Random(1))
        assertFalse("再经过一轮黄昏后吟游诗人醉酒应消退", night3.player(3).drunk)
        assertFalse(night3.player(5).drunk)
    }

    @Test
    fun `送葬者应识别继位恶魔，醉酒陌客不应继续误判，主谋额外日贞洁者处决应结案`() {
        val promotedPlayers = listOf(
            ClocktowerPlayer(1, "f1", "P1", trueRole = ClocktowerRole.UNDERTAKER),
            ClocktowerPlayer(2, "f2", "P2", trueRole = ClocktowerRole.SCARLET_WOMAN, effectiveRole = ClocktowerRole.IMP, apparentRole = ClocktowerRole.IMP, alive = false),
            ClocktowerPlayer(3, "f3", "P3", trueRole = ClocktowerRole.RECLUSE, drunk = true),
            ClocktowerPlayer(4, "f4", "P4", trueRole = ClocktowerRole.VIRGIN),
            ClocktowerPlayer(5, "f5", "P5", trueRole = ClocktowerRole.SOLDIER),
        )
        val undertakerGame = ClocktowerGame(
            day = 2,
            phase = ClocktowerPhase.OTHER_NIGHT,
            players = promotedPlayers,
            lastExecutedSeat = 2,
            script = ClocktowerScript.TROUBLE_BREWING,
        )
        val utInfo = undertakerGame.computeNightInfo(1, random = Random(1))
        assertTrue("继位恶魔被处决后送葬者应看到小恶魔，实际=$utInfo", utInfo.contains("小恶魔"))
        repeat(10) { i ->
            assertFalse("醉酒陌客不应再被误判为邪恶", undertakerGame.registersAsEvil(3, allowMisregistration = true, random = Random(i)))
        }

        val mmGame = ClocktowerGame(
            day = 3,
            phase = ClocktowerPhase.DAY_NOMINATION,
            players = listOf(
                ClocktowerPlayer(1, "f1", "P1", trueRole = ClocktowerRole.MASTERMIND),
                ClocktowerPlayer(2, "f2", "P2", trueRole = ClocktowerRole.IMP, alive = false),
                ClocktowerPlayer(3, "f3", "P3", trueRole = ClocktowerRole.VIRGIN),
                ClocktowerPlayer(4, "f4", "P4", trueRole = ClocktowerRole.EMPATH),
                ClocktowerPlayer(5, "f5", "P5", trueRole = ClocktowerRole.WASHERWOMAN),
            ),
            mastermindExtraDay = true,
            script = ClocktowerScript.TROUBLE_BREWING,
        )
        val afterVirgin = mmGame.beginNomination(nominatorSeat = 4, nomineeSeat = 3, random = Random(1)).game
        assertTrue(afterVirgin.executedToday)
        val settled = afterVirgin.settleDuskAndAdvanceNight(Random(1))
        assertTrue("主谋额外日触发贞洁者处决善良玩家应在黄昏立即结算邪恶获胜", settled.isFinished)
        assertEquals(ClocktowerWinner.EVIL, settled.winner)
    }

    @Test
    fun `邪恶莽夫不泄密队友与伪装，亡骨魔死爪牙与哲学家提示词准确`() {
        val game = ClocktowerGame(
            day = 3,
            phase = ClocktowerPhase.OTHER_NIGHT,
            script = ClocktowerScript.SECTS_AND_VIOLETS,
            demonBluffs = listOf(ClocktowerRole.ARTIST, ClocktowerRole.ORACLE, ClocktowerRole.JUGGLER),
            players = listOf(
                ClocktowerPlayer(1, "f1", "P1", trueRole = ClocktowerRole.GOON, alignmentEvilOverride = true),
                ClocktowerPlayer(2, "f2", "P2", trueRole = ClocktowerRole.WITCH, alive = false, vigormortisRetained = true),
                ClocktowerPlayer(
                    3, "f3", "P3",
                    trueRole = ClocktowerRole.PHILOSOPHER,
                    effectiveRole = ClocktowerRole.EMPATH,
                    apparentRole = ClocktowerRole.EMPATH,
                    philosopherOriginalRole = ClocktowerRole.PHILOSOPHER,
                    abilityUsed = true,
                ),
                ClocktowerPlayer(4, "f4", "P4", trueRole = ClocktowerRole.VIGORMORTIS),
                ClocktowerPlayer(5, "f5", "P5", trueRole = ClocktowerRole.SAVANT),
            ),
        )
        val goonPrompt = ClocktowerPrompt.buildSystemPrompt(game, 1)
        assertFalse("转邪恶的莽夫不应直接获知恶魔队友", goonPrompt.contains("你的邪恶同伴"))
        assertFalse("转邪恶的莽夫不应直接获知恶魔伪装", goonPrompt.contains("不在场的三个善良角色"))

        val witchPrompt = ClocktowerPrompt.buildSystemPrompt(game, 2)
        assertTrue("亡骨魔保留技能的已死爪牙应被明确告知保留夜晚能力", witchPrompt.contains("保留了爪牙技能"))

        val philPrompt = ClocktowerPrompt.buildSystemPrompt(game, 3)
        assertTrue("哲学家变身后应继续按新角色行动", philPrompt.contains("持续以获得的【共情者】"))
        assertFalse("哲学家变身为持续技能角色时不应被误导停止使用技能", philPrompt.contains("请勿再规划发动"))
    }

    @Test
    fun `剧本角色池包含中英对照且公开宣称台账仅摘录公聊本人自称不泄漏私聊`() {
        val players = listOf(
            ClocktowerPlayer(1, "f1", "哈基米", trueRole = ClocktowerRole.MASTERMIND),
            ClocktowerPlayer(2, "f2", "大肥鱼", trueRole = ClocktowerRole.ZOMBUUL),
            ClocktowerPlayer(3, "f3", "墨玄", trueRole = ClocktowerRole.PROFESSOR),
            ClocktowerPlayer(4, "f4", "月汐", trueRole = ClocktowerRole.LUNATIC, apparentRole = ClocktowerRole.ZOMBUUL),
            ClocktowerPlayer(5, "f5", "澜汐", trueRole = ClocktowerRole.PACIFIST),
            ClocktowerPlayer(6, "f6", "龙娘", trueRole = ClocktowerRole.INNKEEPER),
            ClocktowerPlayer(7, "f7", "傻包", trueRole = ClocktowerRole.COURTIER),
            ClocktowerPlayer(8, "f8", "海棠", trueRole = ClocktowerRole.GOSSIP),
        )
        val game = ClocktowerGame(
            day = 4,
            phase = ClocktowerPhase.DAY_PUBLIC,
            players = players,
            script = ClocktowerScript.BAD_MOON_RISING,
        )
        val sysPrompt = ClocktowerPrompt.buildSystemPrompt(game, 3)
        assertTrue("镇民池应含中英对照", sysPrompt.contains("弄臣(Fool)"))
        assertTrue("外来者池应含中英对照", sysPrompt.contains("莽夫(Goon)"))

        val table = com.feature.clocktower.engine.ClocktowerTable(
            game = game,
            transcript = listOf(
                // 私聊跳牌绝不可出现在公开台账里
                com.feature.clocktower.engine.ClocktowerMessage(
                    day = 1,
                    phase = com.feature.clocktower.game.ClocktowerPhase.DAY_WHISPER,
                    seat = 2,
                    kind = com.feature.clocktower.engine.ClocktowerMsgKind.WHISPER,
                    visibility = com.core.table.TableVisibility.Participants(setOf(2, 5)),
                    text = "私聊跟你说，我是祖母，保2号没死过。",
                ),
                // 正常公聊自称（含简化自称与“我摊牌，我是X”）
                com.feature.clocktower.engine.ClocktowerMessage(
                    day = 3,
                    phase = com.feature.clocktower.game.ClocktowerPhase.DAY_PUBLIC,
                    seat = 1,
                    kind = com.feature.clocktower.engine.ClocktowerMsgKind.SPEECH,
                    visibility = com.core.table.TableVisibility.Public,
                    text = "昨夜4号倒下，我摊牌，我是莽夫。一直观望是因为外来者没信息。",
                ),
                com.feature.clocktower.engine.ClocktowerMessage(
                    day = 3,
                    phase = com.feature.clocktower.game.ClocktowerPhase.DAY_PUBLIC,
                    seat = 4,
                    kind = com.feature.clocktower.engine.ClocktowerMsgKind.SPEECH,
                    visibility = com.core.table.TableVisibility.Public,
                    text = "我侍女两夜查的都是边角位，并不是茶艺师。如果我是水手早跳了。",
                ),
                // 讨论他人角色与否定词不应被误统计成3号自称赌徒/教授外他人角色
                com.feature.clocktower.engine.ClocktowerMessage(
                    day = 4,
                    phase = com.feature.clocktower.game.ClocktowerPhase.DAY_PUBLIC,
                    seat = 3,
                    kind = com.feature.clocktower.engine.ClocktowerMsgKind.SPEECH,
                    visibility = com.core.table.TableVisibility.Public,
                    text = "我不是赌徒，2号认的弄臣可能是假的，我非常确定我是教授。",
                ),
                com.feature.clocktower.engine.ClocktowerMessage(
                    day = 4,
                    phase = com.feature.clocktower.game.ClocktowerPhase.DAY_PUBLIC,
                    seat = 7,
                    kind = com.feature.clocktower.engine.ClocktowerMsgKind.SPEECH,
                    visibility = com.core.table.TableVisibility.Public,
                    text = "我是侍臣，首夜点过普卡。",
                ),
            ),
        )
        val convText = ClocktowerPrompt.buildConversation(table, 3, "请发言").single().content
        assertTrue("应收录1号莽夫公开宣称", convText.contains("1号「哈基米」：D3自称【莽夫(外来者)】"))
        assertTrue("应收录4号侍女公开宣称", convText.contains("4号「月汐」：D3自称【侍女(镇民)】"))
        assertTrue("应收录3号教授公开宣称（不受“非常”误伤）", convText.contains("3号「墨玄」：D4自称【教授(镇民)】"))
        assertTrue("应收录7号侍臣公开宣称", convText.contains("7号「傻包」：D4自称【侍臣(镇民)】"))
        assertFalse("私聊中的祖母身份绝不能泄漏到公开台账", convText.contains("祖母"))
        assertFalse("否定句“我不是赌徒”不应误判为自称赌徒", convText.contains("自称【赌徒"))
        assertFalse("条件句“如果我是水手”不应误判为自称水手", convText.contains("自称【水手"))
        assertTrue("应统计镇民与外来者宣称人数及8人标准对照", convText.contains("镇民 3 人、外来者 1 人") && convText.contains("8人默认基准为 5 镇民 / 1 外来者"))
    }
}
