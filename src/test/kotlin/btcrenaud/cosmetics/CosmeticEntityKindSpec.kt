package btcrenaud.cosmetics

import btcrenaud.cosmetics.entries.CosmeticDefinitionEntry
import com.typewritermc.core.entries.Ref
import com.typewritermc.engine.paper.entry.entries.EntityDefinitionEntry
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe

class CosmeticEntityKindSpec : FunSpec({
    // Recette du 15/11 : nameplates et contours, sans modele, journalisaient un avertissement a chaque tick.
    test("a cosmetic without a model is not an entity cosmetic") {
        CosmeticDefinitionEntry(cosmeticId = "nameplate_cos_nebuleuse").isEntityCosmetic shouldBe false
    }

    test("a cosmetic with a model is an entity cosmetic") {
        CosmeticDefinitionEntry(model = Ref("wings_model", EntityDefinitionEntry::class)).isEntityCosmetic shouldBe true
    }
})
