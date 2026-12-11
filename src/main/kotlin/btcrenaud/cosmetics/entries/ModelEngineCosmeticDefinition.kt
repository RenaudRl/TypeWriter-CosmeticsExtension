package btcrenaud.cosmetics.entries

import btcrenaud.cosmetics.modelengine.FallbackItemDisplay
import btcrenaud.cosmetics.modelengine.ModelEngineApi
import btcrenaud.cosmetics.modelengine.ModelEngineCosmeticEntity
import btcrenaud.cosmetics.modelengine.ModelEngineLook
import btcrenaud.cosmetics.modelengine.ModelEngineProbe
import btcrenaud.cosmetics.modelengine.ModelEngineRender
import btcrenaud.cosmetics.modelengine.chooseRender
import com.typewritermc.core.books.pages.Colors
import com.typewritermc.core.entries.Ref
import com.typewritermc.core.extension.annotations.Default
import com.typewritermc.core.extension.annotations.Entry
import com.typewritermc.core.extension.annotations.Help
import com.typewritermc.core.extension.annotations.Max
import com.typewritermc.core.extension.annotations.Min
import com.typewritermc.core.extension.annotations.OnlyTags
import com.typewritermc.core.extension.annotations.Tags
import com.typewritermc.engine.paper.entry.entity.FakeEntity
import com.typewritermc.engine.paper.entry.entity.SimpleEntityDefinition
import com.typewritermc.engine.paper.entry.entries.ConstVar
import com.typewritermc.engine.paper.entry.entries.EntityData
import com.typewritermc.engine.paper.entry.entries.Var
import com.typewritermc.engine.paper.utils.Sound
import com.typewritermc.engine.paper.utils.item.Item
import com.typewritermc.engine.paper.utils.item.SerializedItem
import org.bukkit.Material
import org.bukkit.entity.Player
import org.slf4j.LoggerFactory
import java.util.concurrent.ConcurrentHashMap

/**
 * A ModelEngine 4 model to wear as a cosmetic: the `model` of a cosmetic definition can point to it like to any entity
 * definition. ModelEngine stays optional: without it, or for a blueprint it does not know, the same entry draws an
 * item_display holding [fallbackItem], and says why once in the log.
 */
@Entry(
    "modelengine_cosmetic_definition",
    "A ModelEngine 4 model worn as a cosmetic, with an item fallback",
    Colors.ORANGE,
    "material-symbols:view-in-ar",
)
@Tags("modelengine_cosmetic_definition")
class ModelEngineCosmeticDefinition(
    override val id: String = "",
    override val name: String = "",
    override val displayName: Var<String> = ConstVar(""),
    override val sound: Var<Sound> = ConstVar(Sound.EMPTY),
    @Help("Data of the fallback item_display (scale, translation, brightness...). The ModelEngine model ignores it.")
    @OnlyTags("generic_entity_data", "display_data", "item_data")
    override val data: List<Ref<EntityData<*>>> = emptyList(),

    // Not "blueprintId": Typewriter reads that key of an entry as the entry type.
    @Help("Id of the ModelEngine blueprint to wear (the name of the .bbmodel file ModelEngine imported).")
    val blueprint: String = "",

    @Help("Size of the model, 1 = as modelled. The scale of the cosmetic category multiplies it.")
    @Min(0)
    @Max(16)
    @Default("1.0")
    val scale: Double = 1.0,

    @Help("Animation of the blueprint played while the model stands still. Blank = the one ModelEngine is configured with.")
    @Default("\"idle\"")
    val idleAnimation: String = "idle",

    @Help("Animation of the blueprint played while the model moves (FOLLOW companions). Blank = the one ModelEngine is configured with.")
    @Default("\"walk\"")
    val walkAnimation: String = "walk",

    @Help("Item shown instead of the model when ModelEngine is not running or does not know the blueprint.")
    val fallbackItem: Item = SerializedItem(material = Material.ARMOR_STAND),
) : SimpleEntityDefinition {

    override fun create(player: Player): FakeEntity = create(player, ::FallbackItemDisplay)

    /** [create] with the item_display of the fallback built by [newFallback]: an EntityExtension entity needs PacketEvents running. */
    internal fun create(player: Player, newFallback: (Player, Item) -> FakeEntity): FakeEntity {
        val engine = ModelEngineProbe.find()?.let(ModelEngineApi::bound)
        return when (val render = chooseRender(engine, blueprint) { api, id -> api.hasBlueprint(id) }) {
            is ModelEngineRender.Model -> ModelEngineCosmeticEntity(player, render.engine, ModelEngineLook(blueprint, scale, idleAnimation, walkAnimation))
            is ModelEngineRender.Fallback -> {
                if (reportedFallbacks.add("$id|${render.reason}")) {
                    logger.warn("[Cosmetics] ModelEngine cosmetic '{}' ({}) draws its fallback item: {}.", id, blueprint, render.reason.explanation)
                }
                newFallback(player, fallbackItem)
            }
        }
    }

    private companion object {
        val logger = LoggerFactory.getLogger(ModelEngineCosmeticDefinition::class.java)

        // Once per entry and reason for the life of the server: create() runs at every spawn of the cosmetic.
        val reportedFallbacks: MutableSet<String> = ConcurrentHashMap.newKeySet()
    }
}
