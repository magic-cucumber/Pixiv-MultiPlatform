-keepattributes LineNumberTable,SourceFile

-keepclasseswithmembernames,includedescriptorclasses class * {
    native <methods>;
}

-keepclassmembers enum * {
    public static **[] values();
    public static ** valueOf(java.lang.String);
}

-keepclassmembers class * implements android.os.Parcelable {
    public static final ** CREATOR;
}

-adaptresourcefilenames META-INF/services/*
-adaptresourcefilecontents META-INF/services/*

-keep interface top.kagg886.mkmb.MMKVInternalLog {
    void invoke(int, java.lang.String, java.lang.String);
}
