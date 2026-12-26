plugins {
    id("org.gradle.toolchains.foojay-resolver-convention") version "1.0.0"
}

rootProject.name = "jvm-tech"

include("security", "gc", "servletapi", "concurrency", "multithreading", "proxy", "annotations")
