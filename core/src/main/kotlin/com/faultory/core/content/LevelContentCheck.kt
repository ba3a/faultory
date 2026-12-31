package com.faultory.core.content

/** One offered item, upgrade or target of a level that cannot do useful work there. */
sealed interface LevelContentProblem {
    val levelId: String
    val itemId: String
    val message: String

    data class UnusableQaMachine(override val levelId: String, override val itemId: String) : LevelContentProblem {
        override val message: String
            get() = "QA machine '$itemId' accepts no product that the level makes or receives"
    }

    data class UnmadeInput(
        override val levelId: String,
        override val itemId: String,
        val productId: String
    ) : LevelContentProblem {
        override val message: String
            get() = "Machine '$itemId' needs '$productId', which the level neither makes nor receives"
    }

    data class UnstaffableMachine(override val levelId: String, override val itemId: String) : LevelContentProblem {
        override val message: String
            get() = "Machine '$itemId' needs an operator, and no offered worker is eligible"
    }

    data class UnmadeTarget(override val levelId: String, override val itemId: String) : LevelContentProblem {
        override val message: String
            get() = "Target product '$itemId' cannot be made in the level"
    }

    data class UnreachableUpgrade(override val levelId: String, override val itemId: String) : LevelContentProblem {
        override val message: String
            get() = "Upgrade '$itemId' is not reachable from an offered item"
    }
}

/**
 * The one rule for "a level offers only useful items", shared by the shipped-content test and the
 * editor's level validation. Offered ids that are missing from the catalog are skipped here; the
 * editor reports those as unresolved references. A counter item ([MachineType.FIXTURE]) is sold in
 * every level, useful there or not, so it is never a problem.
 */
object LevelContentCheck {
    fun problems(
        level: LevelDefinition,
        levels: List<LevelDefinition>,
        shopCatalog: ShopCatalog
    ): List<LevelContentProblem> {
        val workersById = shopCatalog.workers.associateBy { it.id }
        val machinesById = shopCatalog.machines.associateBy { it.id }
        val machines = usableMachines(level, machinesById)
        val made = madeBy(machines)
        val available = made + receivedBy(level, levels.associateBy { it.id }, machinesById)
        val offeredWorkers = level.availableWorkerIds.mapNotNull(workersById::get)

        val machineProblems = machines.flatMap { machine ->
            buildList {
                if (machine.type == MachineType.QA && available.none(machine::acceptsProduct)) {
                    add(LevelContentProblem.UnusableQaMachine(level.id, machine.id))
                }
                machine.recipe?.inputs.orEmpty()
                    .filter { it.productId !in available }
                    .forEach { add(LevelContentProblem.UnmadeInput(level.id, machine.id, it.productId)) }
                if (machine.requiresOperator() &&
                    offeredWorkers.none { machine.canBeOperatedBy(it, workersById) }
                ) {
                    add(LevelContentProblem.UnstaffableMachine(level.id, machine.id))
                }
            }
        }

        val reachable =
            reachableUpgrades(level, level.availableWorkerIds) { workersById[it]?.upgradeTree } +
                reachableUpgrades(level, level.availableMachineIds) { machinesById[it]?.upgradeTree }
        val upgradeProblems = level.availableUpgradeIds
            .filter { it !in reachable }
            .map { LevelContentProblem.UnreachableUpgrade(level.id, it) }

        val targetProblems = level.targetProductIds
            .filter { it !in made }
            .map { LevelContentProblem.UnmadeTarget(level.id, it) }

        return machineProblems + upgradeProblems + targetProblems
    }

    /** Offered machines plus the machines the level's upgrades can turn them into. */
    private fun usableMachines(level: LevelDefinition, machinesById: Map<String, MachineSpec>): List<MachineSpec> {
        val upgrades = reachableUpgrades(level, level.availableMachineIds) { machinesById[it]?.upgradeTree }
        return (level.availableMachineIds + upgrades).distinct().mapNotNull(machinesById::get)
            .filter { it.type != MachineType.FIXTURE }
    }

    /** A chain stops at an upgrade the level does not allow, as the game refuses that step. */
    private fun reachableUpgrades(
        level: LevelDefinition,
        offeredIds: List<String>,
        treeOf: (String) -> BinaryUpgradeTree?
    ): Set<String> {
        val allowed = level.availableUpgradeIds.toSet()
        val reached = mutableSetOf<String>()
        val queue = ArrayDeque(offeredIds)
        while (queue.isNotEmpty()) {
            for (id in treeOf(queue.removeFirst())?.upgradeIds().orEmpty()) {
                if (id in allowed && reached.add(id)) queue += id
            }
        }
        return reached
    }

    private fun madeBy(machines: List<MachineSpec>): Set<String> =
        machines.mapNotNull { it.producedProductId() }.toSet()

    /** Everything the supplying levels, and their suppliers in turn, can make. */
    private fun receivedBy(
        level: LevelDefinition,
        levelsById: Map<String, LevelDefinition>,
        machinesById: Map<String, MachineSpec>
    ): Set<String> {
        val visited = mutableSetOf(level.id)
        val queue = ArrayDeque(level.supplyingLevelIds)
        val received = mutableSetOf<String>()
        while (queue.isNotEmpty()) {
            val supplier = levelsById[queue.removeFirst()] ?: continue
            if (!visited.add(supplier.id)) continue
            received += madeBy(usableMachines(supplier, machinesById))
            queue += supplier.supplyingLevelIds
        }
        return received
    }
}
