package btcrenaud.cosmetics

import btcrenaud.cosmetics.entries.ModelEngineCosmeticDefinition
import btcrenaud.cosmetics.modelengine.FallbackReason
import btcrenaud.cosmetics.modelengine.ModelEngineProbe
import btcrenaud.cosmetics.modelengine.ModelEngineRender
import btcrenaud.cosmetics.modelengine.chooseRender
import com.typewritermc.engine.paper.utils.item.Item
import com.typewritermc.engine.paper.utils.item.SerializedItem
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.collections.shouldContainExactly
import io.kotest.matchers.collections.shouldNotContain
import io.kotest.matchers.shouldBe
import io.kotest.matchers.types.shouldBeSameInstanceAs
import io.mockk.mockk
import org.bukkit.Material
import org.bukkit.entity.Player

/**
 * ModelEngine is never on the test classpath, exactly as on a server that does not run it: the entry must draw its
 * fallback item there, and no ModelEngine class may be touched on the way.
 */
class ModelEngineCosmeticSpec : FunSpec({
    test("the probe finds no ModelEngine on a server that does not run it") {
        ModelEngineProbe.find() shouldBe null
    }

    test("the probe finds no ModelEngine API in a class loader that lacks it") {
        ModelEngineProbe.apiClass(ModelEngineCosmeticSpec::class.java.classLoader) shouldBe null
    }

    test("the probe finds the API class in a class loader that has it") {
        ModelEngineProbe.apiClass(ModelEngineCosmeticSpec::class.java.classLoader, className = String::class.java.name) shouldBe String::class.java
    }

    context("choosing between the ModelEngine model and the fallback item") {
        val known = setOf("backpack")
        fun choose(engine: String?, blueprintId: String) = chooseRender(engine, blueprintId) { _, id -> id in known }

        test("without ModelEngine the fallback is drawn") {
            choose(null, "backpack") shouldBe ModelEngineRender.Fallback(FallbackReason.ENGINE_ABSENT)
        }

        test("a blank blueprint id draws the fallback, with or without ModelEngine") {
            choose("engine", " ") shouldBe ModelEngineRender.Fallback(FallbackReason.NO_BLUEPRINT_ID)
            choose(null, "") shouldBe ModelEngineRender.Fallback(FallbackReason.NO_BLUEPRINT_ID)
        }

        test("a blueprint ModelEngine does not know draws the fallback") {
            choose("engine", "wings") shouldBe ModelEngineRender.Fallback(FallbackReason.UNKNOWN_BLUEPRINT)
        }

        test("a known blueprint with ModelEngine draws the model") {
            choose("engine", "backpack") shouldBe ModelEngineRender.Model("engine")
        }

        test("the blueprint is never looked up without ModelEngine") {
            var asked = false
            chooseRender<String>(null, "backpack") { _, _ -> asked = true; true }
            asked shouldBe false
        }
    }

    // Typewriter's Library reads an entry's "blueprintId" key as its entry type, before "type": a field of that name made
    // the entry unloadable ("Could not find entry class ... with type 'adventurer'", bench 07/12).
    test("no field of the entry uses the key Typewriter reads as the entry type") {
        ModelEngineCosmeticDefinition::class.java.declaredFields.map { it.name } shouldNotContain "blueprintId"
    }

    test("the entry draws its fallback item when ModelEngine is absent") {
        val item = SerializedItem(material = Material.FEATHER)
        val definition = ModelEngineCosmeticDefinition(id = "me_backpack", blueprint = "backpack", fallbackItem = item)
        val fallback = RecordingEntity(7)
        val shown = mutableListOf<Item>()

        val entity = definition.create(mockk<Player>(relaxed = true)) { _, fallbackItem -> shown += fallbackItem; fallback }

        entity shouldBeSameInstanceAs fallback
        shown shouldContainExactly listOf(item)
    }
})
