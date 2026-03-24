public interface PresenceTemperatureAdministration {

    void setUserPreference(String user, String room, double temperature);

    double getUserPreference(String user, String room);

    void setDefaultTemperature(String room, double temperature);

    double getDefaultTemperature(String room);
}