package btcrenaud.cosmetics.commands

import btcrenaud.cosmetics.demo.DemoEngine
import btcrenaud.cosmetics.entries.CosmeticsSettingsEntry

/**
 * A command answer: the MiniMessage [template] taken from a [CosmeticsSettingsEntry] field and the
 * [values] sent as unparsed placeholders (`<cosmetic>`, `<player>`, `<count>`), so a name can never inject markup.
 */
internal data class CommandReply(val template: String, val values: Map<String, String> = emptyMap())

internal fun CosmeticsSettingsEntry.denied() = CommandReply(commandDeniedMessage)

internal fun CosmeticsSettingsEntry.menuUnavailable() = CommandReply(menuUnavailableMessage)

internal fun CosmeticsSettingsEntry.playerNotFound() = CommandReply(commandPlayerNotFoundMessage)

internal fun CosmeticsSettingsEntry.cosmeticNotFound(cosmeticId: String) =
    CommandReply(cosmeticNotFoundMessage, mapOf("cosmetic" to cosmeticId))

internal fun CosmeticsSettingsEntry.given(cosmeticLabel: String, playerName: String) =
    CommandReply(giveMessage, mapOf("cosmetic" to cosmeticLabel, "player" to playerName))

internal fun CosmeticsSettingsEntry.received(cosmeticLabel: String) =
    CommandReply(giveReceivedMessage, mapOf("cosmetic" to cosmeticLabel))

internal fun CosmeticsSettingsEntry.removed(cosmeticId: String, playerName: String) =
    CommandReply(removeMessage, mapOf("cosmetic" to cosmeticId, "player" to playerName))

internal fun CosmeticsSettingsEntry.reset(playerName: String) =
    CommandReply(resetMessage, mapOf("player" to playerName))

internal fun CosmeticsSettingsEntry.givenAll(count: Int, playerName: String) =
    CommandReply(giveAllMessage, mapOf("count" to count.toString(), "player" to playerName))

internal fun CosmeticsSettingsEntry.removedAll(count: Int, playerName: String) =
    CommandReply(removeAllMessage, mapOf("count" to count.toString(), "player" to playerName))
internal fun CosmeticsSettingsEntry.equipped(cosmeticLabel: String, playerName: String, success: Boolean) =
    CommandReply(if (success) equipMessage else equipFailedMessage, mapOf("cosmetic" to cosmeticLabel, "player" to playerName))

/** A player refused a cosmetic he equips for himself reads the player-facing refusal, the one the menu and the contract send. */
internal fun CosmeticsSettingsEntry.equipRefused(cosmeticLabel: String) = CommandReply(equipRefusedMessage, mapOf("cosmetic" to cosmeticLabel))

internal fun CosmeticsSettingsEntry.unequipped(cosmeticLabel: String, playerName: String, success: Boolean) =
    CommandReply(if (success) unequipMessage else unequipFailedMessage, mapOf("cosmetic" to cosmeticLabel, "player" to playerName))

internal fun CosmeticsSettingsEntry.unequippedCategory(categoryLabel: String, playerName: String) =
    CommandReply(unequipCategoryMessage, mapOf("category" to categoryLabel, "player" to playerName))

internal fun CosmeticsSettingsEntry.unequippedAll(count: Int, playerName: String) =
    CommandReply(unequipAllMessage, mapOf("count" to count.toString(), "player" to playerName))

internal fun CosmeticsSettingsEntry.unequipUnknown(target: String) =
    CommandReply(unequipUnknownMessage, mapOf("target" to target))

internal fun CosmeticsSettingsEntry.listHeader(playerName: String, owned: Int, total: Int) =
    CommandReply(listHeaderMessage, mapOf("player" to playerName, "owned" to owned.toString(), "total" to total.toString()))

/** One line of `list`; [state] is a label template itself, so it is filled as MiniMessage, not as plain text. */
internal fun CosmeticsSettingsEntry.listLine(name: String, id: String, category: String, state: String) =
    CommandReply(listLineMessage.replace("<state>", state), mapOf("cosmetic" to name, "id" to id, "category" to category))

internal fun CosmeticsSettingsEntry.reloaded() = CommandReply(reloadMessage)

internal fun CosmeticsSettingsEntry.demoInstalled(created: Int, skipped: Int) =
    CommandReply(demoInstalledMessage, mapOf("created" to created.toString(), "skipped" to skipped.toString()))

internal fun CosmeticsSettingsEntry.demoRemoved(removed: Int) =
    CommandReply(demoRemovedMessage, mapOf("removed" to removed.toString()))

internal fun CosmeticsSettingsEntry.demoStatus(pages: Int, total: Int, cosmetics: Int) =
    CommandReply(demoStatusMessage, mapOf("pages" to pages.toString(), "total" to total.toString(), "cosmetics" to cosmetics.toString()))

internal fun CosmeticsSettingsEntry.demoModelsMissing(engine: DemoEngine, models: List<String>) =
    CommandReply(demoModelsMissingMessage, mapOf("engine" to engine.label, "models" to models.joinToString(", "), "folder" to engine.modelFolder))

internal fun CosmeticsSettingsEntry.demoMenuSkipped()= CommandReply(demoMenuSkippedMessage)

internal fun CosmeticsSettingsEntry.demoForeignDraft(pages: List<String>) =
    CommandReply(demoForeignDraftMessage, mapOf("pages" to pages.joinToString(", ")))

internal fun CosmeticsSettingsEntry.demoFailed(error: String) = CommandReply(demoFailedMessage, mapOf("error" to error))
