pluginManagement { repositories { google(); mavenCentral(); gradlePluginPortal() } }
dependencyResolutionManagement { repositories { google(); mavenCentral() } }
rootProject.name = "Member3Identity"
include(":foundation:network", ":feature:identity", ":feature:device", ":demo:identity")
project(":foundation:network").projectDir = file("../../../foundation/network")
project(":feature:identity").projectDir = file("../../../feature/identity")
project(":feature:device").projectDir = file("../../../feature/device")
project(":demo:identity").projectDir = file("..")
project(":foundation").projectDir = file("../../../foundation")
project(":feature").projectDir = file("../../../feature")
project(":demo").projectDir = file("../..")
