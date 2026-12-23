package com.faultory.core.tutorial

import com.faultory.core.content.MachineSpec
import com.faultory.core.content.PurchaseOffer
import com.faultory.core.content.ShopCatalog
import com.faultory.core.content.WorkerProfile
import com.faultory.core.encounters.EvaluationContext
import com.faultory.core.shop.ShopFloor

/** The open level as the hint engine sees it. It only asks [shopFloor], never commands it. */
class HintWorld(
    val levelId: String,
    val shopFloor: ShopFloor,
    shopCatalog: ShopCatalog,
    /** The cards the bank shows. */
    val offers: List<PurchaseOffer>,
    /** Gates the upgrades a unit is offered, the same way the upgrade menu does. */
    val evaluationContext: EvaluationContext
) {
    val workersById: Map<String, WorkerProfile> = shopCatalog.workers.associateBy { it.id }
    val machinesById: Map<String, MachineSpec> = shopCatalog.machines.associateBy { it.id }
}
