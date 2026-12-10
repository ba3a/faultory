package com.faultory.editor.model

import com.faultory.core.content.MachineRecipe
import com.faultory.core.content.MachineSpec
import com.faultory.core.content.MachineType
import com.faultory.core.content.Manuality
import com.faultory.core.content.ProductDefinition
import com.faultory.core.content.WorkerProfile
import com.faultory.core.content.WorkerRole
import com.faultory.core.content.WorkerRoleProfile
import com.faultory.editor.repository.AssetRepository
import com.faultory.editor.ui.tree.AssetSelection

/*
 * The three lists of the shop catalog. Each blank entry gets a skin named after it, so the artist's
 * next step is to upload art into its grid, as for a new ground tile or wall piece.
 */

object ProductCollection : CatalogCollection<ProductDefinition>("product", "Products") {
    override fun entries(repository: AssetRepository) = repository.shopCatalog.products

    override fun store(repository: AssetRepository, entries: List<ProductDefinition>) {
        repository.shopCatalog = repository.shopCatalog.copy(products = entries)
    }

    override fun idOf(entry: ProductDefinition) = entry.id

    override fun withId(entry: ProductDefinition, id: String) = entry.copy(id = id)

    override fun blank(repository: AssetRepository, id: String) =
        ProductDefinition(id = id, saleValue = 0, skin = "product_$id")

    override fun selectionOf(id: String): AssetSelection = AssetSelection.Product(id)
}

object WorkerCollection : CatalogCollection<WorkerProfile>("worker", "Workers") {
    override fun entries(repository: AssetRepository) = repository.shopCatalog.workers

    override fun store(repository: AssetRepository, entries: List<WorkerProfile>) {
        repository.shopCatalog = repository.shopCatalog.copy(workers = entries)
    }

    override fun idOf(entry: WorkerProfile) = entry.id

    override fun withId(entry: WorkerProfile, id: String) = entry.copy(id = id)

    /** A level-1 operator: the one role that needs no other field filled to be usable. */
    override fun blank(repository: AssetRepository, id: String) = WorkerProfile(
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
    override fun entries(repository: AssetRepository) = repository.shopCatalog.machines

    override fun store(repository: AssetRepository, entries: List<MachineSpec>) {
        repository.shopCatalog = repository.shopCatalog.copy(machines = entries)
    }

    override fun idOf(entry: MachineSpec) = entry.id

    override fun withId(entry: MachineSpec, id: String) = entry.copy(id = id)

    /**
     * An automatic producer of the first product. A producer must have a recipe, and an automatic
     * one needs no operator, so the blank depends on nothing but one product.
     */
    override fun blank(repository: AssetRepository, id: String): MachineSpec {
        val productId = repository.shopCatalog.products.firstOrNull()?.id.orEmpty()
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

private const val BLANK_WALK_SPEED = 100f
private const val BLANK_DURATION_SECONDS = 1f
