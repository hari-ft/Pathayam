package com.ftapps.pathayam.domain.units

enum class UnitKind { WEIGHT, VOLUME, COUNT }

enum class UnitKey(val key: String, val kind: UnitKind) {
    PCS("pcs", UnitKind.COUNT),
    KG("kg", UnitKind.WEIGHT),
    G("g", UnitKind.WEIGHT),
    L("L", UnitKind.VOLUME),
    ML("ml", UnitKind.VOLUME),
    PACK("pack", UnitKind.COUNT),
    PACKET("packet", UnitKind.COUNT),
    BOTTLE("bottle", UnitKind.COUNT),
    BOX("box", UnitKind.COUNT),
    TIN("tin", UnitKind.COUNT),
    BUNCH("bunch", UnitKind.COUNT),
    DOZEN("dozen", UnitKind.COUNT);

    val isContainer: Boolean
        get() = this in CONTAINERS

    companion object {
        private val CONTAINERS = setOf(PACK, PACKET, BOTTLE, BOX, TIN, BUNCH)

        fun fromKey(key: String): UnitKey? {
            val wanted = key.trim()
            return entries.firstOrNull { it.key.equals(wanted, ignoreCase = true) }
        }
    }
}
