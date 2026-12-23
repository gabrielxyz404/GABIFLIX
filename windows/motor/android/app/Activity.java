package android.app;
public class Activity extends android.content.Context {
    /** as opções dos testes (gfAudio...); vazio na app */
    public final android.os.Bundle extras = new android.os.Bundle();
    public android.content.Intent getIntent() { return new android.content.Intent(extras); }
}
