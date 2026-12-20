plugins {
    id("org.gradle.toolchains.foojay-resolver-convention") version "1.0.0"
}

rootProject.name = "jvm-tech"

include("servletapi", "concurrency", "multithreading", "proxy", "annotations")
