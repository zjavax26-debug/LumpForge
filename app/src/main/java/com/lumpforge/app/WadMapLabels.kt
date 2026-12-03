package com.lumpforge.app

data class DecodedMapFlags(
    val labels: List<String>,
    val unknownMask: Int
)

/**
 * Vanilla Doom/Doom II editor-number labels and classic map flag decoding.
 * Unknown/custom IDs and flag bits are deliberately preserved for modded WADs.
 */
object WadMapLabels {
    private val thingNames = mapOf(
        1 to "Player1Start",
        2 to "Player2Start",
        3 to "Player3Start",
        4 to "Player4Start",
        5 to "BlueCard",
        6 to "YellowCard",
        7 to "SpiderMastermind",
        8 to "Backpack",
        9 to "ShotgunGuy",
        10 to "GibbedMarine",
        11 to "DeathmatchStart",
        12 to "GibbedMarineExtra",
        13 to "RedCard",
        14 to "TeleportLanding",
        15 to "DeadMarine",
        16 to "Cyberdemon",
        17 to "CellPack",
        18 to "DeadZombieMan",
        19 to "DeadShotgunGuy",
        20 to "DeadDoomImp",
        21 to "DeadDemon",
        22 to "DeadCacodemon",
        23 to "DeadLostSoul",
        24 to "Gibs",
        25 to "DeadStick",
        26 to "LiveStick",
        27 to "HeadOnAStick",
        28 to "HeadsOnAStick",
        29 to "HeadCandles",
        30 to "TallGreenColumn",
        31 to "ShortGreenColumn",
        32 to "TallRedColumn",
        33 to "ShortRedColumn",
        34 to "Candlestick",
        35 to "Candelabra",
        36 to "HeartColumn",
        37 to "SkullColumn",
        38 to "RedSkull",
        39 to "YellowSkull",
        40 to "BlueSkull",
        41 to "EvilEye",
        42 to "FloatingSkull",
        43 to "TorchTree",
        44 to "BlueTorch",
        45 to "GreenTorch",
        46 to "RedTorch",
        47 to "Stalagtite",
        48 to "TechPillar",
        49 to "BloodyTwitch",
        50 to "Meat2",
        51 to "Meat3",
        52 to "Meat4",
        53 to "Meat5",
        54 to "BigTree",
        55 to "ShortBlueTorch",
        56 to "ShortGreenTorch",
        57 to "ShortRedTorch",
        58 to "Spectre",
        59 to "NonsolidMeat2",
        60 to "NonsolidMeat4",
        61 to "NonsolidMeat3",
        62 to "NonsolidMeat5",
        63 to "NonsolidTwitch",
        64 to "Archvile",
        65 to "ChaingunGuy",
        66 to "Revenant",
        67 to "Fatso",
        68 to "Arachnotron",
        69 to "HellKnight",
        70 to "BurningBarrel",
        71 to "PainElemental",
        72 to "CommanderKeen",
        73 to "HangNoGuts",
        74 to "HangBNoBrain",
        75 to "HangTLookingDown",
        76 to "HangTSkull",
        77 to "HangTLookingUp",
        78 to "HangTNoBrain",
        79 to "ColonGibs",
        80 to "SmallBloodPool",
        81 to "BrainStem",
        82 to "SuperShotgun",
        83 to "Megasphere",
        84 to "WolfensteinSS",
        85 to "TechLamp",
        86 to "TechLamp2",
        87 to "BossTarget",
        88 to "BossBrain",
        89 to "BossEye",
        2001 to "Shotgun",
        2002 to "Chaingun",
        2003 to "RocketLauncher",
        2004 to "PlasmaRifle",
        2005 to "Chainsaw",
        2006 to "BFG9000",
        2007 to "Clip",
        2008 to "Shell",
        2010 to "RocketAmmo",
        2011 to "Stimpack",
        2012 to "Medikit",
        2013 to "Soulsphere",
        2014 to "HealthBonus",
        2015 to "ArmorBonus",
        2016 to "EvilSceptre",
        2017 to "UnholyBible",
        2018 to "GreenArmor",
        2019 to "BlueArmor",
        2022 to "InvulnerabilitySphere",
        2023 to "Berserk",
        2024 to "BlurSphere",
        2025 to "RadSuit",
        2026 to "Allmap",
        2028 to "Column",
        2035 to "ExplosiveBarrel",
        2045 to "Infrared",
        2046 to "RocketBox",
        2047 to "Cell",
        2048 to "ClipBox",
        2049 to "ShellBox",
        3001 to "DoomImp",
        3002 to "Demon",
        3003 to "BaronOfHell",
        3004 to "Zombieman",
        3005 to "Cacodemon",
        3006 to "LostSoul",
        5010 to "Pistol",
        5050 to "Stalagmite",
        9050 to "StealthArachnotron",
        9051 to "StealthArchvile",
        9052 to "StealthBaron",
        9053 to "StealthCacodemon",
        9054 to "StealthChaingunGuy",
        9055 to "StealthDemon",
        9056 to "StealthHellKnight",
        9057 to "StealthDoomImp",
        9058 to "StealthFatso",
        9059 to "StealthRevenant",
        9060 to "StealthShotgunGuy",
        9061 to "StealthZombieMan",
        9100 to "ScriptedMarine",
        9101 to "MarineFist",
        9102 to "MarineBerserk",
        9103 to "MarineChainsaw",
        9104 to "MarinePistol",
        9105 to "MarineShotgun",
        9106 to "MarineSSG",
        9107 to "MarineChaingun",
        9108 to "MarineRocket",
        9109 to "MarinePlasma",
        9110 to "MarineRailgun",
        9111 to "MarineBFG"
    )

    fun thingName(type: Int): String =
        thingNames[type] ?: "UnknownOrCustomThingType"

    fun thingCategory(type: Int): String = when (type) {
        in 1..4, 11, 14 -> "Inicio / marcador"
        in 5..6, 8, 13, 17, in 2007..2015, in 2018..2019,
        in 2022..2026, 2045, in 2046..2049, 38, 39, 40, 53, 83 -> "Objeto / recogible"
        7, 9, 16, 58, in 64..69, 71, 72, 84, in 3001..3006 -> "Enemigo"
        in 2001..2006, 82 -> "Arma"
        else -> "Decoración / otro"
    }

    fun thingFlags(flags: Int): DecodedMapFlags {
        val labels = mutableListOf<String>()
        val difficulty = flags and 0x0007
        if (difficulty == 0) {
            labels += "Todas las dificultades"
        } else {
            if (difficulty and 0x0001 != 0) labels += "Fácil (niveles 1–2)"
            if (difficulty and 0x0002 != 0) labels += "Media (nivel 3)"
            if (difficulty and 0x0004 != 0) labels += "Difícil (niveles 4–5)"
        }
        if (flags and 0x0008 != 0) labels += "Emboscada (no despierta por sonido)"
        if (flags and 0x0010 != 0) labels += "Solo multijugador"
        if (flags and 0x0020 != 0) labels += "No aparece en combate a muerte (Boom)"
        if (flags and 0x0040 != 0) labels += "No aparece en cooperativo (Boom)"
        if (flags and 0x0080 != 0) labels += "Amistoso (MBF)"
        return DecodedMapFlags(labels, flags and 0x00ff.inv())
    }

    fun lineFlags(flags: Int): DecodedMapFlags {
        val labels = mutableListOf<String>()
        if (flags and 0x0001 != 0) labels += "Impasable: bloquea jugadores, monstruos y proyectiles"
        if (flags and 0x0002 != 0) labels += "Bloquea monstruos"
        if (flags and 0x0004 != 0) labels += "Dos lados"
        if (flags and 0x0008 != 0) labels += "Textura superior no anclada"
        if (flags and 0x0010 != 0) labels += "Textura inferior no anclada"
        if (flags and 0x0020 != 0) labels += "Secreto en el automapa"
        if (flags and 0x0040 != 0) labels += "Bloquea el sonido"
        if (flags and 0x0080 != 0) labels += "No mostrar en el automapa"
        if (flags and 0x0100 != 0) labels += "Siempre mostrar en el automapa"
        return DecodedMapFlags(labels, flags and 0x01ff.inv())
    }

    fun sectorSpecialName(special: Int): String = when (special) {
        0 -> "Normal"
        1 -> "Luz que parpadea aleatoriamente"
        2 -> "Luz estroboscópica rápida (0,5 s)"
        3 -> "Luz estroboscópica lenta (1 s)"
        4 -> "Daño del 20 % y luz intermitente"
        5 -> "Suelo dañino (10 %)"
        7 -> "Suelo dañino (5 %)"
        8 -> "Luz oscilante"
        9 -> "Secreto"
        10 -> "Puerta: se cierra a los 30 s"
        11 -> "Salida al morir con el efecto activo"
        12 -> "Luz estroboscópica rápida sincronizada"
        13 -> "Luz estroboscópica lenta sincronizada"
        14 -> "Puerta: se abre a los 300 s"
        16 -> "Suelo dañino (20 %)"
        17 -> "Luz con parpadeo aleatorio"
        else -> "Especial de sector $special (extensión o mod)"
    }

    fun unknownFlags(mask: Int): String =
        "Bits no interpretados: 0x" + mask.toString(16).uppercase().padStart(4, '0')
}
