// Root build. All plugin application flows through the build-logic convention
// plugins (see build-logic/convention/src/main/kotlin); they are declared here
// (disabled) as the single registry, so modules only opt in by id.
plugins {
    id("birch.kmp") apply false
    id("birch.compose") apply false
    id("birch.cmp") apply false
    id("birch.android.library") apply false
    id("birch.android.library.kotlin") apply false
    id("birch.android.app") apply false
    id("birch.web.library") apply false
    id("birch.publish") apply false
}
