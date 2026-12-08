// Run after `mvn package`: java -cp target/classes:<jackson jars> examples/Quickstart.java
// Needs CONCIERGE_API_KEY, CONCIERGE_MCP_KEY and CONCIERGE_GUILD_ID.
import com.fasterxml.jackson.databind.JsonNode;
import net.conciergetickets.concierge.ConciergeClient;

public class Quickstart {
    public static void main(String[] args) {
        ConciergeClient concierge = ConciergeClient.fromEnv();

        // REST
        JsonNode page = concierge.tickets().list("open", null, null, 10, null);
        for (JsonNode t : page.path("tickets")) {
            System.out.println(t.path("id").asText() + "  " + t.path("status").asText());
        }

        // Tools API
        System.out.println(concierge.tools().getBillingInfo());
        System.out.println(concierge.tools().call("list_tags"));
    }
}
