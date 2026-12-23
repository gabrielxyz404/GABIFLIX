package android.content;
public class Intent {
    private final android.os.Bundle b;
    public Intent(android.os.Bundle b) { this.b = b; }
    public android.os.Bundle getExtras() { return b; }
}
