import com.google.gson.*;
import java.nio.file.*;
import java.util.*;
import recipeagent.*;
public class F11Replay {
  public static void main(String[] a) throws Exception {
    String key = null;
    for (String l : Files.readAllLines(Path.of(a[0]))) {
      String t = l.strip().replaceFirst("^export ", "");
      if (t.startsWith("LLM_API_KEY=")) key = t.substring(12).strip().replaceAll("^[\"']|[\"']$", "");
    }
    JsonObject step = JsonParser.parseString(Files.readString(Path.of(a[1]))).getAsJsonObject();
    JsonArray in = step.getAsJsonObject("extensions").getAsJsonObject("trace_evidence").getAsJsonArray("spans").get(0)
        .getAsJsonObject().getAsJsonObject("model_content").getAsJsonObject("input").getAsJsonArray("value");
    String system = in.get(0).getAsJsonObject().get("content").getAsString();
    List<ChatMessage> h = new ArrayList<>();
    for (int i = 1; i < in.size(); i++) h.add(new ChatMessage(i % 2 == 1 ? "User" : "AI", in.get(i).getAsJsonObject().get("content").getAsString()));
    int n = Integer.parseInt(a[2]);
    for (int i = 1; i <= n; i++) {
      String r = new HttpLLMClient(key, "claude-haiku-5-5").sendMessage(system, h);
      JsonObject o = JsonParser.parseString(r.substring(r.indexOf('{'))).getAsJsonObject();
      String msg = o.has("message") ? o.get("message").getAsString() : "";
      System.out.println(i + " invalidProfileFields=" + (o.has("invalidProfileFields") ? o.get("invalidProfileFields") : "MISSING")
          + " | mentions removal=" + msg.toLowerCase().contains("purple"));
    }
  }
}
