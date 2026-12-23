package org.json;
import java.util.List;
/** JSON mínimo (o org.json do Android, só com os métodos que o motor usa) */
public class JSONArray {
    final List<Object> items;
    JSONArray(List<Object> items) { this.items = items; }
    public JSONArray(String s) throws Exception { Object v = new JSONObject.P(s).value(); if (!(v instanceof JSONArray)) throw new Exception("não é lista"); items = ((JSONArray) v).items; }
    public int length() { return items.size(); }
    public String optString(int i) { Object o = i >= 0 && i < items.size() ? items.get(i) : null; return o == null ? "" : String.valueOf(o); }
    public JSONObject getJSONObject(int i) throws Exception { JSONObject o = optJSONObject(i); if (o == null) throw new Exception("sem " + i); return o; }
    public JSONObject optJSONObject(int i) { Object o = i >= 0 && i < items.size() ? items.get(i) : null; return o instanceof JSONObject ? (JSONObject) o : null; }
}
