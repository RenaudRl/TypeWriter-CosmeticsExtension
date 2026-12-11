package btcrenaud.cosmetics

import btcrenaud.cosmetics.attach.AttachBounds
import btcrenaud.cosmetics.attach.AttachProblem
import btcrenaud.cosmetics.attach.AttachSettings
import btcrenaud.cosmetics.attach.attachProblem
import btcrenaud.cosmetics.entries.AttachDependencyKind
import btcrenaud.cosmetics.entries.AttachMode
import btcrenaud.cosmetics.entries.AttachModeAdapter
import btcrenaud.cosmetics.entries.AttachModelSource
import btcrenaud.cosmetics.entries.BoneTurn
import btcrenaud.cosmetics.entries.CosmeticCategoryEntry
import btcrenaud.cosmetics.entries.CosmeticDefinitionEntry
import btcrenaud.cosmetics.entries.CosmeticParticleConfig
import btcrenaud.cosmetics.entries.CosmeticsSettingsEntry
import btcrenaud.cosmetics.menu.CosmeticsMenuCatalog
import btcrenaud.cosmetics.menu.RefusalLog
import com.typewritermc.core.entries.Ref
import com.typewritermc.core.extension.annotations.Default
import com.typewritermc.core.extension.annotations.Help
import com.typewritermc.core.extension.annotations.Max
import com.typewritermc.core.extension.annotations.Min
import io.kotest.assertions.withClue
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.collections.shouldContainExactly
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.reflect.KClass
import kotlin.reflect.full.memberProperties

/** the fields of an attached category, their editor schema, and the combinations refused at load. */
class CosmeticAttachFieldsSpec : FunSpec({
    fun property(type: KClass<*>, name: String) = type.memberProperties.first { it.name == name }

    fun IntRange.asDoubles() = first.toDouble()..last.toDouble()

    // name -> (default, editor range). The annotations take an Int: the bounds of a fractional range are floored and ceiled.
    val bounded = mapOf(
        "offsetX" to (0.0 to AttachBounds.OFFSET),
        "offsetY" to (0.0 to AttachBounds.OFFSET),
        "offsetZ" to (0.0 to AttachBounds.OFFSET),
        "scale" to (1.0 to AttachBounds.SCALE),
        "bobAmplitude" to (0.1 to AttachBounds.BOB_AMPLITUDE),
        "bobPeriodTicks" to (60.0 to AttachBounds.BOB_PERIOD_TICKS.asDoubles()),
        "followAhead" to (0.6 to AttachBounds.FOLLOW_AHEAD),
        "followSide" to (0.8 to AttachBounds.FOLLOW_SIDE),
        "followComfortRadius" to (3.0 to AttachBounds.FOLLOW_COMFORT_RADIUS),
        "followMinDistance" to (0.8 to AttachBounds.FOLLOW_MIN_DISTANCE),
        "followMaxSpeed" to (0.4 to AttachBounds.FOLLOW_MAX_SPEED),
        "followSmoothTicks" to (8.0 to AttachBounds.FOLLOW_SMOOTH_TICKS),
        "followTeleportDistance" to (12.0 to AttachBounds.FOLLOW_TELEPORT_DISTANCE),
    )

    test("a category written before the attach fields keeps NONE and the design defaults") {
        val category = CosmeticCategoryEntry()

        category.attachMode shouldBe AttachMode.NONE
        category.modelSource shouldBe AttachModelSource.ENTITY
        category.dependency shouldBe AttachDependencyKind.NONE
        category.boneTurn shouldBe BoneTurn.HEAD
        category.dependencyCategory.isSet shouldBe false
        bounded.forEach { (name, expected) ->
            withClue(name) { (property(CosmeticCategoryEntry::class, name).getter.call(category) as Number).toDouble() shouldBe expected.first }
        }
    }

    test("every category of the bench pages decodes as NONE and is never refused") {
        CosmeticPages.categoryJsons.forEach { json ->
            val category = CosmeticPages.decodeCategory(json)
            withClue(category.id) {
                category.attachMode shouldBe AttachMode.NONE
                category.attachProblem() shouldBe null
                AttachSettings.of(category) shouldBe AttachSettings.of(CosmeticCategoryEntry())
            }
        }
    }

    fun decodeCategory(json: String) = CosmeticPages.decodeCategory(com.google.gson.JsonParser.parseString(json).asJsonObject)

    // The page below still carries the orbit fields that ORBIT dropped (its turning is in the model): they are ignored, not refused.
    test("an attached category decodes from the page JSON the editor writes") {
        val category = decodeCategory(
            """{"id":"totems","name":"totems","type":"cosmetic_category","attachMode":"FLOAT","orbitCount":5,"orbitFrontCone":75,"offsetY":0.5}""",
        )

        category.attachMode shouldBe AttachMode.FLOAT
        category.offsetY shouldBe 0.5
        category.scale shouldBe 1.0
    }

    // HAND was removed: a page written before still names it, along with the fields only HAND read.
    val retiredHandPage = """{"id":"balloons","name":"balloons","type":"cosmetic_category","attachMode":"HAND","offsetY":0.5,"leashAnchor":"anchor_mob","leashAnchorDrop":0.5,"handTurnSpeed":90.0,"handLeadTicks":1.0}"""

    test("a page that still names the removed HAND mode loads, as a NONE category that is not refused, with its other fields kept") {
        val category = decodeCategory(retiredHandPage)

        category.attachMode shouldBe AttachMode.NONE
        category.attachProblem() shouldBe null
        category.offsetY shouldBe 0.5
    }

    test("a mode that no longer exists is read as NONE with one warning naming it, and the modes that exist are read as they are, silently") {
        val warnings = mutableListOf<String>()
        val adapter = AttachModeAdapter { warnings += it }
        fun read(json: String) = adapter.fromJson(json)

        read("\"HAND\"") shouldBe AttachMode.NONE
        warnings.size shouldBe 1
        warnings.single() shouldContain "HAND"
        AttachMode.entries.forEach { mode -> read("\"${mode.name}\"") shouldBe mode }
        warnings.size shouldBe 1
    }

    test("an attach mode is written under its name") {
        AttachMode.entries.forEach { mode -> AttachModeAdapter { }.toJson(mode) shouldBe "\"${mode.name}\"" }
    }

    test("every bounded field carries a help text, a default equal to its value, and the editor bounds of the design") {
        bounded.forEach { (name, expected) ->
            val field = property(CosmeticCategoryEntry::class, name)
            val (default, range) = expected
            withClue(name) {
                field.annotations.filterIsInstance<Help>().single().text.isNotBlank() shouldBe true
                field.annotations.filterIsInstance<Default>().single().json.toDouble() shouldBe default
                field.annotations.filterIsInstance<Min>().single().value shouldBe floor(range.start).toInt()
                field.annotations.filterIsInstance<Max>().single().value shouldBe ceil(range.endInclusive).toInt()
            }
        }
    }

    test("3.35 the particle count is bounded in the editor, 0 to 50, 1 by default, and the direction help says a zero speed does not move it") {
        val count = property(CosmeticParticleConfig::class, "count")

        count.annotations.filterIsInstance<Min>().single().value shouldBe 0
        count.annotations.filterIsInstance<Max>().single().value shouldBe 50
        count.annotations.filterIsInstance<Default>().single().json.toInt() shouldBe 1
        CosmeticParticleConfig().count shouldBe 1
        property(CosmeticParticleConfig::class, "direction").annotations.filterIsInstance<Help>().single().text shouldContain "speed of 0"
    }

    test("every other attach field carries a help text") {
        listOf("attachMode", "modelSource", "dependency", "dependencyCategory", "dependencySlot", "dependencyItems").forEach { name ->
            withClue(name) { property(CosmeticCategoryEntry::class, name).annotations.filterIsInstance<Help>().single().text.isNotBlank() shouldBe true }
        }
    }

    test("the cap of attached entities is a settings field, 8 by default, 1 to 32 in the editor") {
        val field = property(CosmeticsSettingsEntry::class, "maxAttachedEntitiesPerPlayer")

        CosmeticsSettingsEntry().maxAttachedEntitiesPerPlayer shouldBe 8
        field.annotations.filterIsInstance<Default>().single().json shouldBe "8"
        field.annotations.filterIsInstance<Min>().single().value shouldBe AttachBounds.MAX_ATTACHED_ENTITIES.first
        field.annotations.filterIsInstance<Max>().single().value shouldBe AttachBounds.MAX_ATTACHED_ENTITIES.last
        field.annotations.filterIsInstance<Help>().single().text.isNotBlank() shouldBe true
    }

    test("the view radius of attached cosmetics is a settings field, 48 by default, 16 to 128 in the editor") {
        val field = property(CosmeticsSettingsEntry::class, "attachedViewRadius")

        CosmeticsSettingsEntry().attachedViewRadius shouldBe 48
        field.annotations.filterIsInstance<Default>().single().json shouldBe "48"
        field.annotations.filterIsInstance<Min>().single().value shouldBe AttachBounds.VIEW_RADIUS.first
        field.annotations.filterIsInstance<Max>().single().value shouldBe AttachBounds.VIEW_RADIUS.last
        field.annotations.filterIsInstance<Help>().single().text.isNotBlank() shouldBe true
    }

    test("the sending periods of ORBIT, FLOAT and FOLLOW, the FOLLOW minimum step, the jump distance, the safety net of the viewer sync and the ownership recheck are settings fields with their editor bounds") {
        data class Expected(val default: Int, val range: IntRange)
        val expected = mapOf(
            "orbitSendEveryTicks" to Expected(4, AttachBounds.SEND_EVERY_TICKS),
            "floatSendEveryTicks" to Expected(3, AttachBounds.SEND_EVERY_TICKS),
            "followSendEveryTicks" to Expected(2, AttachBounds.SEND_EVERY_TICKS),
            "followMinMoveMilliblocks" to Expected(10, AttachBounds.FOLLOW_MIN_MOVE_MILLIBLOCKS),
            "followMinTurnDegrees" to Expected(1, AttachBounds.FOLLOW_MIN_TURN_DEGREES),
            "attachJumpDistance" to Expected(8, AttachBounds.JUMP_DISTANCE),
            "viewerSyncSafetyNetTicks" to Expected(40, AttachBounds.VIEWER_SYNC_SAFETY_NET_TICKS),
            "ownershipRecheckTicks" to Expected(20, AttachBounds.OWNERSHIP_RECHECK_TICKS),
        )

        expected.forEach { (name, bounds) ->
            val field = property(CosmeticsSettingsEntry::class, name)
            withClue(name) {
                (field.getter.call(CosmeticsSettingsEntry()) as Int) shouldBe bounds.default
                field.annotations.filterIsInstance<Default>().single().json shouldBe bounds.default.toString()
                field.annotations.filterIsInstance<Min>().single().value shouldBe bounds.range.first
                field.annotations.filterIsInstance<Max>().single().value shouldBe bounds.range.last
                field.annotations.filterIsInstance<Help>().single().text.isNotBlank() shouldBe true
            }
        }
    }

    test("3.29 the flight cut is a settings switch on by default, with a return delay of 10 ticks, 0 to 200 in the editor") {
        val switch = property(CosmeticsSettingsEntry::class, "hideAttachedInFlight")
        val delay = property(CosmeticsSettingsEntry::class, "flightReturnDelayTicks")

        CosmeticsSettingsEntry().hideAttachedInFlight shouldBe true
        CosmeticsSettingsEntry().flightReturnDelayTicks shouldBe 10
        switch.annotations.filterIsInstance<Default>().single().json shouldBe "true"
        delay.annotations.filterIsInstance<Default>().single().json shouldBe "10"
        delay.annotations.filterIsInstance<Min>().single().value shouldBe 0
        delay.annotations.filterIsInstance<Max>().single().value shouldBe 200
        listOf(switch, delay).forEach { it.annotations.filterIsInstance<Help>().single().text.isNotBlank() shouldBe true }
    }

    test("a value outside the design bounds is brought back inside them at runtime") {
        val settings = AttachSettings.of(
            CosmeticCategoryEntry(
                offsetX = 9.0, offsetY = -9.0, scale = 0.0, bobAmplitude = 5.0, bobPeriodTicks = 1,
            ),
        )

        settings.offset.x shouldBe 3.0
        settings.offset.y shouldBe -3.0
        settings.scale shouldBe 0.1
        settings.bobAmplitude shouldBe 1.0
        settings.bobPeriodTicks shouldBe 10
    }

    test("the FOLLOW values outside the design bounds are brought back inside them at runtime") {
        val low = AttachSettings.of(
            CosmeticCategoryEntry(
                followAhead = -9.0, followSide = -9.0, followComfortRadius = 0.0, followMinDistance = -1.0,
                followMaxSpeed = 0.0, followSmoothTicks = 0.0, followTeleportDistance = 0.0,
            ),
        )
        val high = AttachSettings.of(
            CosmeticCategoryEntry(
                followAhead = 9.0, followSide = 9.0, followComfortRadius = 99.0, followMinDistance = 99.0,
                followMaxSpeed = 99.0, followSmoothTicks = 999.0, followTeleportDistance = 999.0,
            ),
        )

        fun AttachSettings.values() = listOf(followAhead, followSide, followComfortRadius, followMinDistance, followMaxSpeed, followSmoothTicks, followTeleportDistance)

        low.values() shouldContainExactly listOf(-3.0, -3.0, 1.0, 0.0, 0.05, 1.0, 4.0)
        high.values() shouldContainExactly listOf(3.0, 3.0, 8.0, 3.0, 2.0, 40.0, 48.0)
    }

    test("ORBIT, FLOAT and FOLLOW without a model are refused, BONE without a model is accepted") {
        listOf(AttachMode.ORBIT, AttachMode.FLOAT, AttachMode.FOLLOW).forEach { mode ->
            withClue(mode.name) {
                CosmeticCategoryEntry(attachMode = mode, modelSource = AttachModelSource.NONE).attachProblem() shouldBe AttachProblem.MODEL_REQUIRED
                CosmeticCategoryEntry(attachMode = mode).attachProblem() shouldBe null
            }
        }
        CosmeticCategoryEntry(attachMode = AttachMode.BONE, modelSource = AttachModelSource.NONE).attachProblem() shouldBe null
    }

    test("a COSMETIC dependency on its own category, or on no category, is refused") {
        fun category(target: String) = CosmeticCategoryEntry(
            id = "hats", name = "hats", attachMode = AttachMode.BONE, dependency = AttachDependencyKind.COSMETIC,
            dependencyCategory = Ref(target, CosmeticCategoryEntry::class),
        )

        category("hats").attachProblem() shouldBe AttachProblem.DEPENDS_ON_ITSELF
        category("").attachProblem() shouldBe AttachProblem.NO_DEPENDENCY_TARGET
        category("capes").attachProblem() shouldBe null
    }

    test("a NONE category is never refused, whatever the attach fields hold") {
        CosmeticCategoryEntry(attachMode = AttachMode.NONE, modelSource = AttachModelSource.NONE).attachProblem() shouldBe null
        CosmeticCategoryEntry(
            id = "hats", attachMode = AttachMode.NONE, dependency = AttachDependencyKind.COSMETIC,
            dependencyCategory = Ref("hats", CosmeticCategoryEntry::class),
        ).attachProblem() shouldBe null
    }

    // The refusal of a category takes its cosmetics with it, and says so once for the category, not once per cosmetic.
    fun definition(id: String, category: String) = CosmeticPages.decodeDefinition(
        """{"id":"$id","name":"$id","type":"cosmetic_definition","cosmeticId":"$id","category":"$category"}""",
    )

    val invalid = CosmeticCategoryEntry(id = "totems", name = "totems", attachMode = AttachMode.FLOAT, modelSource = AttachModelSource.NONE)
    val valid = CosmeticCategoryEntry(id = "capes", name = "capes", attachMode = AttachMode.BONE)
    val plain = CosmeticCategoryEntry(id = "hats", name = "hats")
    val categories = listOf(invalid, valid, plain).associateBy { it.id }

    test("the cosmetics of a refused attached category are refused, the others stay") {
        val definitions = listOf(definition("b1", "totems"), definition("c1", "capes"), definition("h1", "hats"), definition("b2", "totems"))
        val refused = mutableListOf<CosmeticDefinitionEntry>()

        val accepted = CosmeticsMenuCatalog.accept(definitions, { categories[it] }) { refused += it }

        accepted.map { it.id }.shouldContainExactly("c1", "h1")
        refused.map { it.id }.shouldContainExactly("b1", "b2")
    }

    test("a refused category is logged once, naming the category, however many cosmetics it holds") {
        val logged = mutableListOf<String>()
        val log = RefusalLog({ categories[it] }) { logged += it }

        listOf("b1", "b2", "b3", "b1").forEach { log.report(definition(it, "totems")) }

        logged.size shouldBe 1
        logged.single() shouldContain "totems"
        logged.single() shouldContain "FLOAT"
    }

    test("a definition refused for a broken category reference is still logged once per definition, as before") {
        val logged = mutableListOf<String>()
        val log = RefusalLog({ categories[it] }) { logged += it }

        log.report(definition("x1", "no_such_category"))
        log.report(definition("x1", "no_such_category"))
        log.report(definition("x2", "no_such_category"))

        logged.size shouldBe 2
        logged.first() shouldContain "x1"
        logged.first() shouldContain "no_such_category"
    }
})
