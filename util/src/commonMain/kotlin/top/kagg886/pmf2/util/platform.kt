package top.kagg886.pmf2.util

public sealed interface Platform {
    public companion object;

    public sealed interface Android : Platform {
        public val version: Int
        public data class Phone(public override val version: Int) : Android
        public data class Pad(public override val version: Int) : Android
    }

    public sealed interface Apple : Platform {
        public data object IPhoneOS : Apple
        public data object IPadOS : Apple
    }

    public sealed interface Desktop : Platform {
        public data object Windows : Desktop
        public data object Linux : Desktop
        public data object MacOS : Desktop
    }
}

public expect val Platform.Companion.current: Platform
