package dev.babananick.birch.resources.gradle;

import org.gradle.api.provider.Property;

public abstract class BirchResourcesExtension {
    /** Generated Kotlin package; baseline default `<group>.<module>.resources`. */
    public abstract Property<String> getPackageName();

    /** Generated root object name; default `Res`. */
    public abstract Property<String> getObjectName();

    /** KMP source set containing `birchResources`; default `commonMain`. */
    public abstract Property<String> getSourceSet();

    /** Locale assigned to base `values/`; default `en`. */
    public abstract Property<String> getFallbackLocale();

    /** Kotlin visibility: `public` or `internal`. */
    public abstract Property<String> getVisibility();
}
