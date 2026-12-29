package com.workkit.workbench.core.navigation

sealed class WorkBenchDestination(val route: String) {
    data object BrowserHome : WorkBenchDestination("browser_home")
    data object Tools : WorkBenchDestination("tools")
    data object Queue : WorkBenchDestination("queue")
    data object Logs : WorkBenchDestination("logs")
    data object SmartBrowser : WorkBenchDestination("smart_browser")
    data object VideoGrab : WorkBenchDestination("videograb")
    data object Compressor : WorkBenchDestination("compressor")
    data object Editor : WorkBenchDestination("editor")
    data object ImageConverter : WorkBenchDestination("image_converter")
    data object HealthApi : WorkBenchDestination("health_api")
    data object Downloads : WorkBenchDestination("downloads")
    data object Settings : WorkBenchDestination("settings")
}
