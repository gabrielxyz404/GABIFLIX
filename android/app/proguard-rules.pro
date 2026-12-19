# R8 do FramePlay (release). Sem ofuscação: os nomes das classes ficam (relatórios de erro legíveis, testes de emulador que leem nomes de vistas).
-dontobfuscate

# libVLC: o código nativo chama métodos e campos Java pelo nome (JNI) e a app lê getStats/campos por reflexão (VlcEngine)
-keep class org.videolan.** { *; }
-dontwarn org.videolan.**

# JNI: classes com métodos nativos e o tradutor nativo (a biblioteca chama de volta pelo nome)
-keepclasseswithmembernames class * { native <methods>; }
-keep class io.github.gabrielxyz404.gabiflix.NativeBergamot { *; }

# pontes JavaScript (WebView do telemóvel e o leitor de trailers da TV): só os métodos anotados são chamados pela página
-keepclassmembers class * { @android.webkit.JavascriptInterface <methods>; }
-keepattributes JavascriptInterface,Signature,*Annotation*,EnclosingMethod,InnerClasses,SourceFile,LineNumberTable

# serialização Java e Parcelable (se alguma classe os usar)
-keepclassmembers class * implements java.io.Serializable {
    private static final java.io.ObjectStreamField[] serialPersistentFields;
    private void writeObject(java.io.ObjectOutputStream);
    private void readObject(java.io.ObjectInputStream);
    java.lang.Object writeReplace();
    java.lang.Object readResolve();
}

# Glide: as transformações têm um ID por texto (updateDiskCacheKey) e o Glide cria módulos por nome
-keep public class * implements com.bumptech.glide.module.GlideModule
-keep class * extends com.bumptech.glide.module.AppGlideModule { <init>(...); }
-keep public enum com.bumptech.glide.load.ImageHeaderParser$** { **[] $VALUES; public *; }
-keep class * extends com.bumptech.glide.load.resource.bitmap.BitmapTransformation { *; }

# media3/ExoPlayer: traz as suas regras; o resto vem por reflexão do próprio media3 (renderizadores opcionais, não usados aqui)
-dontwarn androidx.media3.**
-dontwarn org.checkerframework.**
-dontwarn javax.annotation.**
-dontwarn org.codehaus.mojo.animal_sniffer.**
-dontwarn com.google.errorprone.annotations.**
