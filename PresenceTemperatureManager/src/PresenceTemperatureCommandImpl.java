import org.apache.felix.ipojo.annotations.Component;
import org.apache.felix.ipojo.annotations.Instantiate;
import org.apache.felix.ipojo.annotations.Requires;
import fr.liglab.adele.icasa.command.handler.Command;
import fr.liglab.adele.icasa.command.handler.CommandProvider;

@Component
@Instantiate(name = "presence.temperature.command")
@CommandProvider(namespace = "presence")
public class PresenceTemperatureCommandImpl {

    @Requires
    private PresenceTemperatureAdministration adminService;

    @Command
    public void setPref(String user, String room, String temp) {
        adminService.setUserPreference(user, room, Double.parseDouble(temp));
    }

    @Command
    public void getPref(String user, String room) {
        double temp = adminService.getUserPreference(user, room);
        System.out.println(user + "'s preference for " + room + " = " + temp + "°C");
    }

    @Command
    public void setDefault(String room, String temp) {
        adminService.setDefaultTemperature(room, Double.parseDouble(temp));
    }

    @Command
    public void getDefault(String room) {
        double temp = adminService.getDefaultTemperature(room);
        System.out.println("Default temp for " + room + " = " + temp + "°C");
    }
}