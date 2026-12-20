plugins {
    application
}

dependencies {
    implementation("org.eclipse.jetty.ee11:jetty-ee11-servlet:12.1.15")
    implementation("org.thymeleaf:thymeleaf:3.1.5.RELEASE")
    implementation("com.fasterxml.jackson.core:jackson-databind:2.21.1")
    runtimeOnly("org.slf4j:slf4j-simple:2.0.17")
}

application {
    mainClass.set("app.Main")
}
