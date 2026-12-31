plugins {
    `kotlin-dsl`
}

// Gradle's embedded Kotlin compiler and javac must emit the same bytecode on JDK 25.
java {
    sourceCompatibility = JavaVersion.VERSION_21
    targetCompatibility = JavaVersion.VERSION_21
}

kotlin {
    compilerOptions.jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_21)
}

gradlePlugin {
    plugins {
        create("androidApplication") {
            id = "qdhelper.android.application"
            implementationClass = "com.xiyunmn.qdhelper.buildlogic.AndroidApplicationConventionPlugin"
        }
        create("androidLibrary") {
            id = "qdhelper.android.library"
            implementationClass = "com.xiyunmn.qdhelper.buildlogic.AndroidLibraryConventionPlugin"
        }
        create("androidResourceLibrary") {
            id = "qdhelper.android.resource-library"
            implementationClass = "com.xiyunmn.qdhelper.buildlogic.AndroidResourceLibraryConventionPlugin"
        }
        create("androidFeature") {
            id = "qdhelper.android.feature"
            implementationClass = "com.xiyunmn.qdhelper.buildlogic.AndroidFeatureConventionPlugin"
        }
        create("androidResourceFeature") {
            id = "qdhelper.android.resource-feature"
            implementationClass = "com.xiyunmn.qdhelper.buildlogic.AndroidResourceFeatureConventionPlugin"
        }
    }
}

dependencies {
    implementation("com.android.tools.build:gradle:9.1.1")
}
