package com.faultory.core.theme

import kotlinx.serialization.Serializable

/**
 * The look of the interface (`content/ui-theme.json`). Colours are `#RRGGBB` or `#RRGGBBAA`. Every
 * default is the value the game ships with.
 */
@Serializable
data class UiTheme(
    val boot: Boot = Boot(),
    val floor: Floor = Floor(),
    val accents: Accents = Accents(),
    val machines: Machines = Machines(),
    val workers: Workers = Workers(),
    val products: Products = Products(),
    val scenery: Scenery = Scenery(),
    val map: FactoryMap = FactoryMap(),
    val hud: Hud = Hud(),
    val bank: Bank = Bank(),
    val itemCard: ItemCard = ItemCard(),
    val completion: Completion = Completion(),
    val upgrade: Upgrade = Upgrade(),
    val menu: Menu = Menu(),
    val gameMenu: GameMenu = GameMenu(),
    val hints: Hints = Hints(),
    val waves: Waves = Waves(),
    val capture: Capture = Capture(),
    val motion: Motion = Motion(),
    val font: Font = Font(),
    val art: Art = Art()
) {
    /** The boot screen and its progress bar. */
    @Serializable
    data class Boot(
        val clear: String = "#0A0D12",
        val progressBackground: String = "#232B33",
        val progressFill: String = "#51A8B2",
        val progressBorder: String = "#8C99A3",
        /** The curtain that closes and opens between two screens. */
        val curtain: String = "#0A0D12"
    )

    /** The shop floor's ground and what is marked on it. */
    @Serializable
    data class Floor(
        val clear: String = "#0F1217",
        val beltFill: String = "#33546B",
        val beltOutline: String = "#5E89AA",
        val gridLine: String = "#2D3842",
        val wetTile: String = "#4CA5D88C",
        val assignmentGlow: String = "#8CA88E",
        val assignmentHover: String = "#F9E09B",
        val previewValid: String = "#3DAF7F99",
        val previewInvalid: String = "#C6493F8C",
        val previewInvalidBorder: String = "#F7917F",
        val orientationWorker: String = "#F7F9FC",
        val orientationMachine: String = "#26282D",
        val recipeInput: String = "#8CC6EA",
        val recipeOutput: String = "#F4D156",
        val failureBlink: String = "#F7473D",
        val door: String = "#6B4F35",
        val doorFrame: String = "#C9A877",
        val doorLight: String = "#FFC247B2",
        /** The bubbles over a worker who had a beverage. */
        val tipsy: String = "#B86BE0"
    )

    /** Shared by several parts of the interface. */
    @Serializable
    data class Accents(
        val highlight: String = "#FCE59E",
        val highlightText: String = "#FFEFB5",
        val secondaryText: String = "#C1CCD6",
        val starEarned: String = "#FFD63D",
        val starEmpty: String = "#727584"
    )

    /** Machines drawn as shapes. */
    @Serializable
    data class Machines(
        val fillUnknown: String = "#494F56",
        val fillHumanProducer: String = "#BC723D",
        val fillAutomaticProducer: String = "#CCA338",
        val fillHumanQa: String = "#497CAD",
        val fillSecurityCamera: String = "#6B4C8C",
        val fillFixture: String = "#5E8C4A",
        val fillOther: String = "#339EA3",
        val outlineUnknown: String = "#939EA8",
        val outlineProducer: String = "#F9C966",
        val outlineSecurityCamera: String = "#C69EF2",
        val outlineFixture: String = "#B5E09A",
        val outlineOther: String = "#AADDE5",
        /** The cracks over a broken machine. */
        val broken: String = "#F0562B",
        /** How far its repair has got. */
        val repair: String = "#8FE388",
        /** The seconds until an update lets it go on. */
        val updateText: String = "#8CC6EA"
    )

    /** Workers drawn as shapes. */
    @Serializable
    data class Workers(
        val fillProducerOperator: String = "#DB8E4C",
        val fillQa: String = "#38AFD1",
        val fillSecurity: String = "#6B4C8C",
        val fillCleaner: String = "#59C69E",
        val fillVisitor: String = "#D86BA8",
        val fillUnknown: String = "#A8AFBA",
        /** The robot head over a worker in a costume. */
        val costume: String = "#9FB4C4",
        val costumeDetail: String = "#F2C14E",
        /** What a protester breaks a machine with. */
        val tool: String = "#C9B799",
        val outline: String = "#E2F2F9"
    )

    /** Products drawn as shapes, and the tint of faulty art. */
    @Serializable
    data class Products(
        val fill: String = "#DBE2BC",
        val sabotaged: String = "#E53D47",
        val defective: String = "#D37533",
        val outlineOnBelt: String = "#F7F7DB",
        val outlineOnFloor: String = "#E8EFF7"
    )

    /** Where scenery has neither art nor an authored colour. */
    @Serializable
    data class Scenery(
        val wall: String = "#4A4F57",
        val missingTerrain: String = "#FF00FF"
    )

    /** The factory map. */
    @Serializable
    data class FactoryMap(
        val clear: String = "#0F1217",
        val belt: String = "#383D44",
        val beltEdge: String = "#8C9199",
        val roofs: List<String> = listOf("#B74F3D", "#3D84A3", "#759347", "#C18E38"),
        val ridge: String = "#FFFFFF38",
        val wall: String = "#C9B799",
        val door: String = "#4C382D",
        val window: String = "#72B7DB",
        val unplaced: String = "#546075",
        val brighten: String = "#FFFFFF2D",
        val sign: String = "#1E2128",
        val signMark: String = "#F4EDD6",
        val progressSign: String = "#F2A82D",
        val highlight: String = "#FFF9E5",
        val recommended: String = "#FFCC33",
        val missingColor: String = "#FF00FF",
        val panel: String = "#1C212BF4",
        val panelBorder: String = "#8C9BA8",
        val button: String = "#337584",
        val buttonDisabled: String = "#3D3F47",
        val text: String = "#EFF2F4",
        val mutedText: String = "#B7C1D1",
        val disabledText: String = "#848993",
        val hintText: String = "#FFC675"
    )

    /** The band above the shop floor, with the cash, the goals, the quality and the time left. */
    @Serializable
    data class Hud(
        val band: String = "#1C2128",
        val meterTrack: String = "#38424C",
        val meterPassing: String = "#449E68",
        val meterFailing: String = "#B74944",
        val meterThreshold: String = "#F9E09B",
        val goalFill: String = "#D8A83A",
        val shiftFill: String = "#51A8B2",
        val coin: String = "#FFD63D",
        val coinRim: String = "#A87A1E",
        val cashText: String = "#F2F4F7",
        val cashGainText: String = "#8FE388",
        val cashLossText: String = "#F48C8C",
        val button: String = "#28333D",
        val buttonHovered: String = "#3D4F5E",
        val buttonStart: String = "#306D49",
        val buttonPaused: String = "#725B28",
        val buttonBorder: String = "#8C9BA8",
        val buttonBorderHovered: String = "#F9E09B",
        val titleText: String = "#F2F4F7",
        val buttonText: String = "#E5EDF2"
    )

    /** The band of workers and machines below the shop floor. */
    @Serializable
    data class Bank(
        val band: String = "#191C23",
        val badge: String = "#F4D67A",
        val badgeText: String = "#191C23",
        val card: String = "#2D353F",
        val cardHovered: String = "#3D4956",
        val cardSelected: String = "#4F8EA0",
        val cardBorder: String = "#707C89",
        val workerStripe: String = "#35AFD1",
        val machineStripe: String = "#BF8738",
        val counterItemStripe: String = "#5E8C4A",
        val headerText: String = "#EDF2F7",
        val titleText: String = "#F2F4F7",
        val hintText: String = "#BCC9D6",
        val dimmedText: String = "#727A84"
    )

    /** The card that describes a worker or machine. */
    @Serializable
    data class ItemCard(
        val fill: String = "#212833",
        val border: String = "#8C9BA8",
        val bodyText: String = "#EAF2F7",
        val headingText: String = "#35AFD1",
        val dimmedText: String = "#848E99",
        val flavourText: String = "#BCAF8C"
    )

    /** The modal at the end of a shift. */
    @Serializable
    data class Completion(
        val overlay: String = "#515459B7",
        val background: String = "#1C2126F9",
        val border: String = "#E0E5EA",
        val headerPassed: String = "#2D7049",
        val headerFailed: String = "#7A302D",
        val button: String = "#2D3844",
        val buttonHovered: String = "#445666",
        val buttonBorder: String = "#ADBCC9",
        val titleText: String = "#F4F7F9",
        val bodyText: String = "#CCD6E0",
        val mixTitleText: String = "#EAF2F7",
        val buttonText: String = "#EDF2F7",
        val failureText: String = "#F48E84"
    )

    /** The modal that offers upgrades. */
    @Serializable
    data class Upgrade(
        val overlay: String = "#0C0F14B7",
        val background: String = "#1C2126F9",
        val border: String = "#E0E5EA",
        val option: String = "#2D353F",
        val optionHovered: String = "#4F8EA0",
        val optionUnaffordable: String = "#663D42",
        val optionBorder: String = "#707C89",
        val workerStripe: String = "#35AFD1",
        val machineStripe: String = "#BF8738",
        val titleText: String = "#F4F7F9",
        val optionTitleText: String = "#F2F4F7",
        val optionHintText: String = "#BCC9D6",
        val unaffordableText: String = "#F48C8C"
    )

    /** The context menu of a placed object. */
    @Serializable
    data class Menu(
        val background: String = "#232830F9",
        val border: String = "#8C9BA8",
        val option: String = "#303A47",
        val optionHovered: String = "#475666",
        val optionBorder: String = "#ADBCC9",
        val optionText: String = "#EAF2F7",
        /** An option that costs more than there is. */
        val dimmedText: String = "#848E99"
    )

    /** The main menu, the pause menu and the pages behind them. */
    @Serializable
    data class GameMenu(
        val overlay: String = "#0C0F14B7",
        val background: String = "#1C2126F9",
        val border: String = "#8C9BA8",
        val item: String = "#28333D",
        val itemSelected: String = "#3D4F5E",
        val itemBorder: String = "#707C89",
        val titleText: String = "#F4F7F9",
        val itemText: String = "#E5EDF2",
        val bodyText: String = "#CCD6E0"
    )

    /** Tutorial hints. */
    @Serializable
    data class Hints(
        val accent: String = "#F4D67A",
        val softAccent: String = "#998751",
        val outline: String = "#E5EDF2",
        val box: String = "#212833",
        val text: String = "#F9FCFF"
    )

    /** The list of waves in prep, and the banner before each one. */
    @Serializable
    data class Waves(
        val list: String = "#1C2128D8",
        val listBorder: String = "#8C9BA8",
        val titleText: String = "#FFEFB5",
        val bodyText: String = "#EAF2F7",
        val banner: String = "#7A4A1EE5",
        val bannerBorder: String = "#FFC247",
        val bannerText: String = "#FFF6DD"
    )

    /** Capture mode's status line, which no footage holds. */
    @Serializable
    data class Capture(
        val statusText: String = "#FF6666"
    )

    /** How long the interface's movements take, in seconds. 0 leaves one out. */
    @Serializable
    data class Motion(
        /** The curtain closes over a screen that goes, and opens on the next one. */
        val fadeOutSeconds: Float = 0.18f,
        val fadeInSeconds: Float = 0.3f,
        /** The HUD's cash rolls to its new value. */
        val cashSeconds: Float = 0.4f,
        /** The results count the products, then a star lands every [starSeconds]. */
        val countSeconds: Float = 0.9f,
        val starSeconds: Float = 0.45f,
        /** A star lands from [popScale] times its size. */
        val popSeconds: Float = 0.3f,
        val popScale: Float = 2f
    )

    /** [file] is relative to the assets; sizes are in pixels of the virtual screen. */
    @Serializable
    data class Font(
        val file: String = "fonts/ui.ttf",
        val size: Int = 16,
        /** For titles and the numbers that matter most. */
        val largeSize: Int = 32
    )

    /** The skins that interface parts draw instead of their shapes. An empty slot keeps its shape. */
    @Serializable
    data class Art(
        val panel: NinePatch = NinePatch(),
        val button: NinePatch = NinePatch(),
        val card: NinePatch = NinePatch(),
        val meter: Stretched = Stretched(),
        val meterFill: Stretched = Stretched(),
        val star: Stretched = Stretched(),
        val coin: Stretched = Stretched(),
        val lock: Stretched = Stretched(),
        val mapMarker: Stretched = Stretched(),
        val hintPointer: Stretched = Stretched(),
        val menuRow: NinePatch = NinePatch()
    )

    /** Art whose corners keep their size. */
    @Serializable
    data class NinePatch(val skin: String? = null, val insets: Insets = Insets())

    /** Art stretched over its whole area. */
    @Serializable
    data class Stretched(val skin: String? = null)

    /** The widths of a nine-patch frame's edges, in pixels of the frame. */
    @Serializable
    data class Insets(val left: Int = 0, val right: Int = 0, val top: Int = 0, val bottom: Int = 0)
}
