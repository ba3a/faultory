package com.faultory.core.screens.shopfloor

import com.badlogic.gdx.graphics.Color
import com.faultory.core.content.MachineSpec
import com.faultory.core.content.MachineType
import com.faultory.core.content.Manuality
import com.faultory.core.content.WorkerRole
import com.faultory.core.shop.ProductFaultReason
import com.faultory.core.theme.ThemeColors

fun ThemeColors.machineFill(machine: MachineSpec?): Color {
    val machines = theme.machines
    val text = when {
        machine == null -> machines.fillUnknown
        machine.type == MachineType.PRODUCER && machine.manuality == Manuality.HUMAN_OPERATED ->
            machines.fillHumanProducer
        machine.type == MachineType.PRODUCER && machine.manuality == Manuality.AUTOMATIC ->
            machines.fillAutomaticProducer
        machine.type == MachineType.QA && machine.manuality == Manuality.HUMAN_OPERATED -> machines.fillHumanQa
        machine.type == MachineType.SECURITY_CAMERA -> machines.fillSecurityCamera
        machine.type == MachineType.FIXTURE -> machines.fillFixture
        else -> machines.fillOther
    }
    return this[text]
}

fun ThemeColors.machineOutline(machine: MachineSpec?): Color {
    val machines = theme.machines
    val text = when {
        machine == null -> machines.outlineUnknown
        machine.type == MachineType.PRODUCER -> machines.outlineProducer
        machine.type == MachineType.SECURITY_CAMERA -> machines.outlineSecurityCamera
        machine.type == MachineType.FIXTURE -> machines.outlineFixture
        else -> machines.outlineOther
    }
    return this[text]
}

fun ThemeColors.workerFill(role: WorkerRole?): Color {
    val workers = theme.workers
    val text = when (role) {
        WorkerRole.PRODUCER_OPERATOR -> workers.fillProducerOperator
        WorkerRole.QA -> workers.fillQa
        WorkerRole.SECURITY -> workers.fillSecurity
        WorkerRole.CLEANER -> workers.fillCleaner
        WorkerRole.VISITOR -> workers.fillVisitor
        null -> workers.fillUnknown
    }
    return this[text]
}

fun ThemeColors.productFill(faultReason: ProductFaultReason?): Color {
    val products = theme.products
    val text = when (faultReason) {
        ProductFaultReason.SABOTAGE -> products.sabotaged
        ProductFaultReason.PRODUCTION_DEFECT -> products.defective
        null -> products.fill
    }
    return this[text]
}

/** Tint applied to a product sprite when its skin has no fault mask. Null when sound. */
fun ThemeColors.productFaultTint(faultReason: ProductFaultReason?): Color? =
    faultReason?.let(::productFill)
