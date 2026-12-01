package com.rideassist.core.adapters

/** Looks up the adapter for the app currently in the foreground. Unknown packages are ignored. */
class AdapterRegistry(adapters: List<RideAppAdapter>) {
    private val byPackage: Map<String, RideAppAdapter> =
        adapters.filter { it.packageName.isNotBlank() }.associateBy { it.packageName }
    private val byId: Map<String, RideAppAdapter> = adapters.associateBy { it.appId }

    val all: List<RideAppAdapter> = adapters
    val packages: Set<String> get() = byPackage.keys

    fun forPackage(pkg: String?): RideAppAdapter? = pkg?.let { byPackage[it] }
    fun forId(id: String): RideAppAdapter? = byId[id]
}
