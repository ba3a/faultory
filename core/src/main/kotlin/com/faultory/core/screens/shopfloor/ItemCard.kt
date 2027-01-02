package com.faultory.core.screens.shopfloor

import com.faultory.core.config.GameConfig
import com.faultory.core.content.FaultyProductStrategy
import com.faultory.core.content.FixtureProfile
import com.faultory.core.content.LevelDefinition
import com.faultory.core.content.MachineSpec
import com.faultory.core.content.MachineType
import com.faultory.core.content.PurchaseOffer
import com.faultory.core.content.QaMachineProfile
import com.faultory.core.content.WorkerProfile
import com.faultory.core.content.WorkerRole
import com.faultory.core.content.WorkerRoleProfile
import com.faultory.core.encounters.Condition
import com.faultory.core.encounters.EvaluationContext
import com.faultory.core.i18n.CatalogMessageKey
import com.faultory.core.i18n.Messages
import com.faultory.core.i18n.UiMessageKey
import com.faultory.core.shop.PlacedShopObjectKind
import kotlin.math.roundToInt

enum class ItemCardStyle { TITLE, PRICE, PURPOSE, HEADING, BODY, DIMMED, FLAVOUR }

/** One paragraph of an item card; [indent] counts steps from the left. */
data class ItemCardLine(val text: String, val style: ItemCardStyle = ItemCardStyle.BODY, val indent: Int = 0)

/**
 * What an item card says about one bank offer: name, price, purpose, stats from the catalog, the
 * upgrade tree with what cannot be had marked, and a flavour line. Unlocks are those of [context],
 * upgrades those of [level].
 */
class ItemCardContent(
    private val catalog: CatalogLookup,
    private val level: LevelDefinition,
    private val context: EvaluationContext
) {
    fun linesFor(offer: PurchaseOffer): List<ItemCardLine> = when (offer.kind) {
        PlacedShopObjectKind.WORKER -> workerLines(catalog.workerProfilesById.getValue(offer.catalogId))
        PlacedShopObjectKind.MACHINE -> machineLines(catalog.machineSpecsById.getValue(offer.catalogId))
    }

    private fun workerLines(worker: WorkerProfile): List<ItemCardLine> = buildList {
        addHeader(
            name = Messages.catalog(CatalogMessageKey.WORKER_DISPLAYNAME, worker.id),
            price = worker.hireCost,
            purpose = Messages.catalog(CatalogMessageKey.WORKER_PURPOSE, worker.id)
        )
        add(body(UiMessageKey.ITEM_CARD_WALK_SPEED, worker.walkSpeed / GameConfig.tileSize))
        worker.roleProfiles.forEach { addRole(it) }
        addUpgrades(worker.id) { id ->
            catalog.workerProfilesById[id]?.let {
                UpgradeNode(
                    name = Messages.catalog(CatalogMessageKey.WORKER_DISPLAYNAME, id),
                    price = it.hireCost,
                    unlockCondition = it.unlockCondition,
                    upgradeIds = it.upgradeTree?.upgradeIds().orEmpty()
                )
            }
        }
        add(ItemCardLine(Messages.catalog(CatalogMessageKey.WORKER_FLAVOUR, worker.id), ItemCardStyle.FLAVOUR))
    }

    private fun machineLines(machine: MachineSpec): List<ItemCardLine> = buildList {
        addHeader(
            name = Messages.catalog(CatalogMessageKey.MACHINE_DISPLAYNAME, machine.id),
            price = machine.installCost,
            purpose = Messages.catalog(CatalogMessageKey.MACHINE_PURPOSE, machine.id)
        )
        when (machine.type) {
            MachineType.PRODUCER -> addRecipe(machine)
            MachineType.QA -> addQa(machine)
            MachineType.SECURITY_CAMERA -> add(body(UiMessageKey.ITEM_CARD_GUARDED))
            MachineType.FIXTURE -> addFixture(machine)
        }
        addUpgrades(machine.id) { id ->
            catalog.machineSpecsById[id]?.let {
                UpgradeNode(
                    name = Messages.catalog(CatalogMessageKey.MACHINE_DISPLAYNAME, id),
                    price = it.installCost,
                    unlockCondition = it.unlockCondition,
                    upgradeIds = it.upgradeTree?.upgradeIds().orEmpty()
                )
            }
        }
        add(ItemCardLine(Messages.catalog(CatalogMessageKey.MACHINE_FLAVOUR, machine.id), ItemCardStyle.FLAVOUR))
    }

    private fun MutableList<ItemCardLine>.addHeader(name: String, price: Int, purpose: String) {
        add(ItemCardLine(name, ItemCardStyle.TITLE))
        add(ItemCardLine(Messages.format(UiMessageKey.BANK_PRICE, price), ItemCardStyle.PRICE))
        add(ItemCardLine(purpose, ItemCardStyle.PURPOSE))
    }

    private fun MutableList<ItemCardLine>.addRole(profile: WorkerRoleProfile) {
        when (profile.role) {
            WorkerRole.PRODUCER_OPERATOR -> {
                add(heading(UiMessageKey.ITEM_CARD_OPERATOR))
                profile.defectChance?.let { add(stat(UiMessageKey.ITEM_CARD_OPERATOR_DEFECTS, percent(it))) }
                add(stat(UiMessageKey.ITEM_CARD_SABOTAGE, percent(profile.sabotageChance)))
            }

            WorkerRole.QA -> if (profile.isEmployableAsQa) {
                add(heading(UiMessageKey.ITEM_CARD_QA))
                val inspection = QaMachineProfile(
                    inspectionDurationSeconds = requireNotNull(profile.inspectionDurationSeconds),
                    detectionAccuracy = requireNotNull(profile.detectionAccuracy),
                    falsePositiveChance = profile.falsePositiveChance,
                    faultyProductStrategy = requireNotNull(profile.faultyProductStrategy)
                )
                addInspection(inspection, profile.acceptedProductIds, indent = 1)
            }

            WorkerRole.SECURITY -> {
                add(heading(UiMessageKey.ITEM_CARD_SECURITY))
                profile.eyesightRadius?.let { add(stat(UiMessageKey.ITEM_CARD_EYESIGHT, it)) }
            }

            // They come by themselves; no bank card offers one.
            WorkerRole.CLEANER, WorkerRole.VISITOR -> Unit
        }
    }

    private fun MutableList<ItemCardLine>.addRecipe(machine: MachineSpec) {
        val recipe = requireNotNull(machine.recipe)
        val output = productName(recipe.outputProductId)
        if (recipe.inputs.isEmpty()) {
            add(body(UiMessageKey.ITEM_CARD_MAKES, output))
        } else {
            val inputs = recipe.inputs.joinToString(" + ") { input ->
                val name = productName(input.productId)
                if (input.quantity > 1) "${input.quantity} x $name" else name
            }
            add(body(UiMessageKey.ITEM_CARD_RECIPE, inputs, output))
        }
        add(body(UiMessageKey.ITEM_CARD_PRODUCTION_TIME, recipe.durationSeconds))
        add(body(UiMessageKey.ITEM_CARD_DEFECTS, percent(recipe.defectChance)))
        add(body(if (machine.requiresOperator()) UiMessageKey.ITEM_CARD_OPERATED else UiMessageKey.ITEM_CARD_AUTOMATIC))
    }

    private fun MutableList<ItemCardLine>.addQa(machine: MachineSpec) {
        val profile = machine.qaProfile ?: return
        addInspection(profile, machine.productIds, indent = 0)
    }

    private fun MutableList<ItemCardLine>.addFixture(machine: MachineSpec) {
        when (val profile = requireNotNull(machine.fixtureProfile)) {
            is FixtureProfile.Area -> add(body(UiMessageKey.ITEM_CARD_REACH, profile.radiusTiles))
            is FixtureProfile.SnackTable -> {
                add(body(UiMessageKey.ITEM_CARD_SNACK_LURE, profile.radiusTiles))
                add(body(UiMessageKey.ITEM_CARD_SNACK_GUESTS, profile.effectRadiusTiles))
            }
            is FixtureProfile.CoffeeMachine -> {
                add(body(UiMessageKey.ITEM_CARD_REACH, profile.radiusTiles))
                add(body(UiMessageKey.ITEM_CARD_COFFEE, profile.tipsySeconds))
            }
            is FixtureProfile.CardboardBox -> {
                add(body(UiMessageKey.ITEM_CARD_BOX_LURE, profile.radiusTiles))
                add(body(UiMessageKey.ITEM_CARD_BOX_STAY, profile.staySeconds))
            }
            is FixtureProfile.LeakyBarrel -> {
                add(body(UiMessageKey.ITEM_CARD_BARREL_WET, profile.radiusTiles))
                add(body(UiMessageKey.ITEM_CARD_BARREL_WRITE_UPS, profile.writeUpsPerVisit, profile.repeatSeconds))
            }
            FixtureProfile.Decoy -> Unit
            is FixtureProfile.PaperworkDesk -> {
                add(body(UiMessageKey.ITEM_CARD_DESK_LURE, profile.radiusTiles))
                add(body(UiMessageKey.ITEM_CARD_DESK_FORMS, profile.formSeconds))
            }
        }
        if (machine.requiresOperator()) add(body(UiMessageKey.ITEM_CARD_GUARDED))
    }

    private fun MutableList<ItemCardLine>.addInspection(
        profile: QaMachineProfile,
        acceptedProductIds: List<String>,
        indent: Int
    ) {
        add(body(UiMessageKey.ITEM_CARD_INSPECTION, profile.inspectionDurationSeconds).copy(indent = indent))
        add(body(UiMessageKey.ITEM_CARD_ACCURACY, percent(profile.detectionAccuracy)).copy(indent = indent))
        add(body(UiMessageKey.ITEM_CARD_FALSE_POSITIVE, percent(profile.falsePositiveChance)).copy(indent = indent))
        val outcome = when (profile.faultyProductStrategy) {
            FaultyProductStrategy.DESTROY -> UiMessageKey.ITEM_CARD_FAULTY_DESTROYED
            FaultyProductStrategy.PUT_ON_FREE_TILE -> UiMessageKey.ITEM_CARD_FAULTY_SET_ASIDE
            FaultyProductStrategy.HAND_TO_PRODUCER -> UiMessageKey.ITEM_CARD_FAULTY_RETURNED
        }
        add(body(outcome).copy(indent = indent))
        val accepts = if (acceptedProductIds.isEmpty()) {
            body(UiMessageKey.ITEM_CARD_ACCEPTS_ALL)
        } else {
            body(UiMessageKey.ITEM_CARD_ACCEPTS, acceptedProductIds.joinToString { productName(it) })
        }
        add(accepts.copy(indent = indent))
    }

    private fun MutableList<ItemCardLine>.addUpgrades(rootId: String, nodeFor: (String) -> UpgradeNode?) {
        val tree = mutableListOf<ItemCardLine>()
        val visited = mutableSetOf(rootId)

        fun walk(ids: List<String>, depth: Int) {
            for (id in ids) {
                val node = nodeFor(id) ?: continue
                if (!visited.add(id)) continue
                tree += upgradeLine(id, node, depth)
                walk(node.upgradeIds, depth + 1)
            }
        }
        walk(nodeFor(rootId)?.upgradeIds.orEmpty(), depth = 1)
        if (tree.isEmpty()) return
        add(heading(UiMessageKey.ITEM_CARD_UPGRADES))
        addAll(tree)
    }

    private fun upgradeLine(id: String, node: UpgradeNode, depth: Int): ItemCardLine {
        val text = "${node.name}  ${Messages.format(UiMessageKey.BANK_PRICE, node.price)}"
        val mark = when {
            id !in level.availableUpgradeIds -> UiMessageKey.ITEM_CARD_NOT_ON_LEVEL
            !node.unlockCondition.evaluate(context) -> UiMessageKey.ITEM_CARD_LOCKED
            else -> return ItemCardLine(text, ItemCardStyle.BODY, depth)
        }
        return ItemCardLine("$text (${Messages.text(mark)})", ItemCardStyle.DIMMED, depth)
    }

    private fun productName(productId: String): String =
        Messages.catalog(CatalogMessageKey.PRODUCT_DISPLAYNAME, productId)

    private fun heading(key: UiMessageKey) = ItemCardLine(Messages.text(key), ItemCardStyle.HEADING)

    private fun body(key: UiMessageKey, vararg args: Any) =
        ItemCardLine(if (args.isEmpty()) Messages.text(key) else Messages.format(key, *args))

    /** A stat under a role's heading. */
    private fun stat(key: UiMessageKey, value: Any) = body(key, value).copy(indent = 1)

    private fun percent(chance: Float): Int = (chance * PERCENT).roundToInt()

    private data class UpgradeNode(
        val name: String,
        val price: Int,
        val unlockCondition: Condition,
        val upgradeIds: List<String>
    )

    private companion object {
        const val PERCENT = 100f
    }
}
