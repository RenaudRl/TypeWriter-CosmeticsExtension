package btcrenaud.cosmetics.entries

import com.google.gson.TypeAdapter
import com.google.gson.annotations.JsonAdapter
import com.google.gson.stream.JsonReader
import com.google.gson.stream.JsonWriter
import com.typewritermc.core.extension.annotations.Help
import org.slf4j.LoggerFactory

/** How the cosmetics of a category follow the player. */
@JsonAdapter(AttachModeAdapter::class)
enum class AttachMode {
    @Help("Default behaviour: the cosmetic follows the player according to the rotation mode of its definition. The other attach settings are ignored.")
    NONE,

    @Help("The model is carried as a passenger of the player (backpack, wings): it turns with the look of the player or with his body, as the `boneTurn` setting of the category says (the look by default).")
    BONE,

    @Help("Several models circle around the player (spheres), regardless of the direction the player is looking.")
    ORBIT,

    @Help("The model floats beside the player with a slight sway, and never turns with the player.")
    FLOAT,

    @Help("The model is a companion that walks behind the player at its own pace, and is placed back near the player if it is too far. The walk and rest animations come from the BetterModel definition.")
    FOLLOW,
}

/**
 * Reads the attach mode of a page. A page written before a mode was removed (HAND) still names it, and Gson would give the
 * category a null where the code expects a mode: a mode that no longer exists is read as [AttachMode.NONE] instead, with
 * one warning, so the page still loads and the category only loses its attach behaviour until it is edited.
 */
internal class AttachModeAdapter(private val warn: (String) -> Unit) : TypeAdapter<AttachMode>() {
    // The no-argument constructor is the one Gson calls for the annotation of AttachMode.
    constructor() : this({ message -> logger.warn(message) })

    override fun read(reader: JsonReader): AttachMode {
        val name = reader.nextString()
        return AttachMode.entries.firstOrNull { it.name == name } ?: AttachMode.NONE.also {
            warn("[Cosmetics] A category uses the attach mode '$name', which no longer exists: it is read as NONE. Pick one of ${AttachMode.entries.joinToString()} in the web editor.")
        }
    }

    override fun write(writer: JsonWriter, value: AttachMode) {
        writer.value(value.name)
    }

    private companion object {
        val logger = LoggerFactory.getLogger("Cosmetics")
    }
}

/** The yaw of the player that a BONE model turns with (KO 6 of bench 6: the body lags the look by up to 50 degrees). */
enum class BoneTurn {
    @Help("The model turns with the look of the player: it is never behind his head, even standing still after a half-turn.")
    HEAD,

    @Help("The model turns with the body of the player, which the game keeps up to 50 degrees behind the head: seen from outside, a standing player can have the model askew from his head. Behaviour before 09/12.")
    BODY;

    /** The yaw this turn takes, given where the player looks ([headYaw]) and where his body points ([bodyYaw]), in degrees. */
    fun yaw(headYaw: Float, bodyYaw: Float): Float = when (this) {
        HEAD -> headYaw
        BODY -> bodyYaw
    }
}

/** Where the model of an attached category comes from. */
enum class AttachModelSource {
    @Help("The model of the cosmetic definition (an EntityExtension item_display entity carrying an item, or a BetterModel model).")
    ENTITY,

    @Help("No model: only the particles of the definition are used. Not possible with ORBIT, FLOAT or FOLLOW, which need a model to place.")
    NONE,
}

/** What must hold for an attached category to be drawn. Read on one level only, so no cycle is possible. */
enum class AttachDependencyKind {
    @Help("No condition.")
    NONE,

    @Help("The player must wear, in the chosen slot, one of the items in the list (CraftEngine ids or materials).")
    WORN_ITEM,

    @Help("The chosen category must have an equipped cosmetic. Only that equipment is read: if that cosmetic itself depends on something else, it is not followed.")
    COSMETIC,
}
