package com.faultory.editor.model

import com.faultory.core.content.CostumeDefinition
import com.faultory.core.content.MachineRecipe
import com.faultory.core.content.MachineSpec
import com.faultory.core.content.MachineType
import com.faultory.core.content.Manuality
import com.faultory.core.content.ProductDefinition
import com.faultory.core.content.WorkerProfile
import com.faultory.core.content.WorkerRole
import com.faultory.core.content.WorkerRoleProfile
import com.faultory.editor.ui.tree.AssetSelection

/*
 * The lists of the shop catalog. Each blank entry with a skin gets one named after it, so the artist's
 * next step is to upload art into its grid, as for a new ground tile or wall piece.
 */

object ProductCollection : CatalogCollection<ProductDefinition>("product", "Products") {
    override fun entries(document: EditorDocument) = document.shopCatalog.products

    override fun store(document: EditorDocument, entries: List<ProductDefinition>) =
        document.copy(shopCatalog = document.shopCatalog.copy(products = entries))

    override fun idOf(entry: ProductDefinition) = entry.id

    override fun withId(entry: ProductDefinition, id: String) = entry.copy(id = id)

    override fun blank(document: EditorDocument, id: String) =
        ProductDefinition(id = id, saleValue = 0, skin = "product_$id")

    override fun selectionOf(id: String): AssetSelection = AssetSelection.Product(id)
}

object WorkerCollection : CatalogCollection<WorkerProfile>("worker", "Workers") {
    override fun entries(document: EditorDocument) = document.shopCatalog.workers

    override fun store(document: EditorDocument, entries: List<WorkerProfile>) =
        document.copy(shopCatalog = document.shopCatalog.copy(workers = entries))

    override fun idOf(entry: WorkerProfile) = entry.id

    override fun withId(entry: WorkerProfile, id: String) = entry.copy(id = id)

    /** A level-1 operator: the one role that needs no other field filled to be usable. */
    override fun blank(document: EditorDocument, id: String) = WorkerProfile(
        id = id,
        level = 1,
        hireCost = 0,
        walkSpeed = BLANK_WALK_SPEED,
        skin = "worker_$id",
        roleProfiles = listOf(
            WorkerRoleProfile(role = WorkerRole.PRODUCER_OPERATOR, taskDurationSeconds = BLANK_DURATION_SECONDS)
        ),
    )

    override fun selectionOf(id: String): AssetSelection = AssetSelection.Worker(id)
}

object MachineCollection : CatalogCollection<MachineSpec>("machine", "Machines") {
    override fun entries(document: EditorDocument) = document.shopCatalog.machines

    override fun store(document: EditorDocument, entries: List<MachineSpec>) =
        document.copy(shopCatalog = document.shopCatalog.copy(machines = entries))

    override fun idOf(entry: MachineSpec) = entry.id

    override fun withId(entry: MachineSpec, id: String) = entry.copy(id = id)

    /**
     * An automatic producer of the first product. A producer must have a recipe, and an automatic
     * one needs no operator, so the blank depends on nothing but one product.
     */
    override fun blank(document: EditorDocument, id: String): MachineSpec {
        val productId = document.shopCatalog.products.firstOrNull()?.id.orEmpty()
        return MachineSpec(
            id = id,
            level = 1,
            type = MachineType.PRODUCER,
            manuality = Manuality.AUTOMATIC,
            skin = "machine_$id",
            productIds = listOfNotNull(productId.takeIf(String::isNotEmpty)),
            installCost = 0,
            operationDurationSeconds = BLANK_DURATION_SECONDS,
            recipe = MachineRecipe(
                inputs = emptyList(),
                outputProductId = productId,
                durationSeconds = BLANK_DURATION_SECONDS,
            ),
        )
    }

    override fun selectionOf(id: String): AssetSelection = AssetSelection.Machine(id)
}

object CostumeCollection : CatalogCollection<CostumeDefinition>("costume", "Costumes") {
    override fun entries(document: EditorDocument) = document.shopCatalog.costumes

    override fun store(document: EditorDocument, entries: List<CostumeDefinition>) =
        document.copy(shopCatalog = document.shopCatalog.copy(costumes = entries))

    override fun idOf(entry: CostumeDefinition) = entry.id

    override fun withId(entry: CostumeDefinition, id: String) = entry.copy(id = id)

    /** It slows nobody down. */
    override fun blank(document: EditorDocument, id: String) = CostumeDefinition(id = id, price = 0, speedFactor = 1f)

    override fun selectionOf(id: String): AssetSelection = AssetSelection.Costume(id)
}

private const val BLANK_WALK_SPEED = 100f
private const val BLANK_DURATION_SECONDS = 1f
