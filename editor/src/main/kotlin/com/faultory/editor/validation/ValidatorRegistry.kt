package com.faultory.editor.validation

import com.faultory.editor.ui.tree.AssetSelection

object ValidatorRegistry {
    private val validators: Map<Class<out AssetSelection>, Validator<out AssetSelection>> = mapOf(
        AssetSelection.Product::class.java to ProductValidator,
        AssetSelection.Worker::class.java to WorkerValidator,
        AssetSelection.Machine::class.java to MachineValidator,
        AssetSelection.Costume::class.java to CostumeValidator,
        AssetSelection.Visitor::class.java to VisitorValidator,
        AssetSelection.Level::class.java to LevelValidator,
        AssetSelection.Blueprint::class.java to BlueprintValidator,
        AssetSelection.Scenery::class.java to SceneryValidator,
        AssetSelection.Encounter::class.java to EncounterValidator,
        AssetSelection.NamedCondition::class.java to NamedConditionValidator,
        AssetSelection.Hint::class.java to HintValidator,
        AssetSelection.TutorialRoot::class.java to TutorialValidator,
        AssetSelection.Interaction::class.java to InteractionValidator,
        AssetSelection.InteractionsRoot::class.java to InteractionsValidator,
        AssetSelection.MapRoot::class.java to FactoryMapValidator,
        AssetSelection.MapElement::class.java to MapElementValidator,
        AssetSelection.InterfaceTexts::class.java to InterfaceTextsValidator,
        AssetSelection.InterfaceTheme::class.java to UiThemeValidator,
        AssetSelection.Sounds::class.java to SoundCatalogValidator,
        AssetSelection.Effects::class.java to EffectCatalogValidator,
    )

    fun validate(selection: AssetSelection, context: ValidationContext): List<ValidationIssue> {
        @Suppress("UNCHECKED_CAST")
        val validator = validators[selection.javaClass] as? Validator<AssetSelection> ?: return emptyList()
        return validator.validate(selection, context)
    }

    fun hasBlockingErrors(issues: List<ValidationIssue>): Boolean {
        return issues.any { it.severity == Severity.ERROR }
    }
}
