pluginManagement { repositories { google(); mavenCentral(); gradlePluginPortal() } }
dependencyResolutionManagement {
    repositories { google(); mavenCentral() }
    versionCatalogs {
        create("libs") { from(files("../../../../gradle/libs.versions.toml")) }
    }
}
rootProject.name = "Member3Identity"
include(":foundation:network", ":feature:identity", ":feature:device", ":demo:identity")
include(":foundation:contracts", ":foundation:realtime", ":foundation:n4", ":feature:chat")
project(":foundation:contracts").projectDir = file("../../../foundation/contracts")
project(":foundation:realtime").projectDir = file("../../../foundation/realtime")
project(":foundation:n4").projectDir = file("../../../foundation/n4")
project(":feature:chat").projectDir = file("../../../feature/chat")
project(":foundation:network").projectDir = file("../../../foundation/network")
project(":feature:identity").projectDir = file("../../../feature/identity")
project(":feature:device").projectDir = file("../../../feature/device")
project(":demo:identity").projectDir = file("..")
project(":foundation").projectDir = file("../../../foundation")
project(":feature").projectDir = file("../../../feature")
project(":demo").projectDir = file("../..")
