package btcrenaud.cosmetics

import btcrenaud.cosmetics.entries.CosmeticDefinitionEntry
import btcrenaud.cosmetics.service.CosmeticItemModelService
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe

/** the item model service reads the definitions of the entries as they are now, so a reload changes the rendering without a restart. */
class CosmeticDefinitionReloadSpec : FunSpec({
    fun definition(id: String, itemModel: String) =
        CosmeticDefinitionEntry(id = id, name = id, itemModel = itemModel, applicableCraftEngineIds = listOf("example:any_item"))

    test("a definition replaced by a reload changes the model rendered for the same cosmetic id") {
        val entries = mutableMapOf("reload_a" to definition("reload_a", "example:before"))
        fun rendered() = CosmeticItemModelService.activeItemModelDefinitions(listOf("reload_a")) { entries[it] }.map { it.itemModel }

        rendered() shouldBe listOf("example:before")

        entries["reload_a"] = definition("reload_a", "example:after") // the entries are reloaded: a new object under the same id
        rendered() shouldBe listOf("example:after")
    }

    test("a definition removed by a reload is no longer rendered") {
        val entries = mutableMapOf("reload_b" to definition("reload_b", "example:model"))
        fun rendered() = CosmeticItemModelService.activeItemModelDefinitions(listOf("reload_b")) { entries[it] }

        rendered().size shouldBe 1

        entries.remove("reload_b")
        rendered().size shouldBe 0
    }

    test("an entity cosmetic and an unknown id are left out") {
        val entries = mapOf("entity_c" to CosmeticDefinitionEntry(id = "entity_c"))
        CosmeticItemModelService.activeItemModelDefinitions(listOf("entity_c", "no_such_id")) { entries[it] }.size shouldBe 0
    }

    test("two active ids of the same definition are rendered once") {
        val entries = mapOf("dup_d" to definition("dup_d", "example:model"))
        CosmeticItemModelService.activeItemModelDefinitions(listOf("dup_d", "dup_d")) { entries[it] }.size shouldBe 1
    }
})
