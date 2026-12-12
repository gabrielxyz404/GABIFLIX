package android.net;
public class Uri { String s; public static Uri parse(String x){Uri u=new Uri();u.s=x;return u;} public String getPath(){return s;} }
