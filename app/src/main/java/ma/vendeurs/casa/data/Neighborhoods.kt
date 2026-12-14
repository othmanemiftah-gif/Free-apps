package ma.vendeurs.casa.data

data class Area(val name: String, val lat: Double, val lon: Double)

object Areas {
    val list = listOf(
        Area("Hay El Baraka", 33.6170, -7.5000),
        Area("Sidi Bernoussi", 33.6191, -7.5003),
        Area("Sidi Moumen", 33.5844, -7.5072),
        Area("Aïn Sebaâ", 33.6060, -7.5388),
        Area("Hay Mohammadi", 33.5841, -7.5570),
        Area("Aïn Chock", 33.5371, -7.5982),
        Area("Sbata", 33.5377, -7.5640),
        Area("Ben M'Sick", 33.5641, -7.5797),
        Area("Hay El Fida", 33.5670, -7.6050),
        Area("Derb Sultan", 33.5721, -7.5958),
        Area("Maârif", 33.5708, -7.6283),
        Area("Sidi Belyout", 33.5959, -7.6199),
        Area("Anfa", 33.5786, -7.6906),
        Area("Aïn Diab", 33.5812, -7.6844),
        Area("Hay Hassani", 33.5470, -7.6782),
        Area("Oulfa", 33.5513, -7.6843),
        Area("Californie", 33.5412, -7.6260)
    )

    val default: Area get() = list.first()

    fun byName(name: String): Area = list.firstOrNull { it.name == name } ?: default
}
