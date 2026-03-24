import fr.liglab.adele.icasa.device.GenericDevice;
import fr.liglab.adele.icasa.device.presence.PresenceSensor;
import fr.liglab.adele.icasa.device.DeviceListener;
import fr.liglab.adele.icasa.service.location.PersonLocationService;
import temperature.conf.TemperatureConfiguration;

import java.util.*;

public class PresenceTemperatureManagerImpl implements DeviceListener, PresenceTemperatureAdministration {

    public static final String LOCATION_PROPERTY_NAME = "Location";
    public static final String LOCATION_UNKNOWN = "unknown";

    private Map<String, Map<String, Double>> userPreferences;
    private Map<String, Double> defaultTemps;
    private Map<String, Set<String>> roomOccupants;
    private Timer pollingTimer;

    private PresenceSensor[] presenceSensors;
    private PersonLocationService personLocationService;
    private TemperatureConfiguration temperatureConfig;

    public PresenceTemperatureManagerImpl() {
    }

    // ===== LIFECYCLE =====

    public void start() {
        System.out.println("[PresenceTempManager] Component is starting...");

        userPreferences = new HashMap<String, Map<String, Double>>();
        defaultTemps = new HashMap<String, Double>();
        roomOccupants = new HashMap<String, Set<String>>();

        defaultTemps.put("bedroom", 20.0);
        defaultTemps.put("livingroom", 18.0);
        defaultTemps.put("kitchen", 15.0);
        defaultTemps.put("bathroom", 23.0);

        Map<String, Double> paulPrefs = new HashMap<String, Double>();
        paulPrefs.put("bedroom", 22.0);
        paulPrefs.put("livingroom", 19.0);
        paulPrefs.put("kitchen", 20.0);
        paulPrefs.put("bathroom", 24.0);
        userPreferences.put("Paul", paulPrefs);

        Map<String, Double> mariePrefs = new HashMap<String, Double>();
        mariePrefs.put("bedroom", 20.0);
        mariePrefs.put("livingroom", 21.0);
        mariePrefs.put("kitchen", 18.0);
        mariePrefs.put("bathroom", 23.0);
        userPreferences.put("Marie", mariePrefs);

        for (String room : defaultTemps.keySet()) {
            roomOccupants.put(room, new HashSet<String>());
        }

        pollingTimer = new Timer(true);
        pollingTimer.scheduleAtFixedRate(new TimerTask() {
            @Override
            public void run() {
                checkAllRooms();
            }
        }, 2000, 2000);
    }

    public synchronized void stop() {
        System.out.println("[PresenceTempManager] Component is stopping...");
        if (pollingTimer != null) {
            pollingTimer.cancel();
        }
        for (PresenceSensor sensor : presenceSensors) {
            sensor.removeListener(this);
        }
    }

    // ===== ADMINISTRATION =====

    public void setUserPreference(String user, String room, double temperature) {
        if (!userPreferences.containsKey(user)) {
            userPreferences.put(user, new HashMap<String, Double>());
        }
        userPreferences.get(user).put(room, temperature);
        System.out.println("[PresenceTempManager] Set " + user + "'s pref for " + room + " to " + temperature + "°C");

        if (roomOccupants.containsKey(room) && roomOccupants.get(room).contains(user)) {
            double targetTemp = computeTargetTemperature(room);
            System.out.println("[PresenceTempManager] Recalculating " + room + " -> " + targetTemp + "°C");
            if (temperatureConfig != null) {
                temperatureConfig.setTargetedTemperature(room, targetTemp);
            }
        }
    }

    public double getUserPreference(String user, String room) {
        Map<String, Double> prefs = userPreferences.get(user);
        if (prefs != null && prefs.containsKey(room)) {
            return prefs.get(room);
        }
        return defaultTemps.containsKey(room) ? defaultTemps.get(room) : 20.0;
    }

    public void setDefaultTemperature(String room, double temperature) {
        defaultTemps.put(room, temperature);
        System.out.println("[PresenceTempManager] Default for " + room + " set to " + temperature + "°C");
    }

    public double getDefaultTemperature(String room) {
        return defaultTemps.containsKey(room) ? defaultTemps.get(room) : 20.0;
    }

    // ===== POLLING =====

    private synchronized void checkAllRooms() {
        if (personLocationService == null || defaultTemps == null) {
            return;
        }

        for (String room : defaultTemps.keySet()) {
            Set<String> currentPeople = personLocationService.getPersonInZone(room);
            if (currentPeople == null) {
                currentPeople = new HashSet<String>();
            }

            Set<String> previousPeople = roomOccupants.containsKey(room)
                ? new HashSet<String>(roomOccupants.get(room))
                : new HashSet<String>();

            for (String person : currentPeople) {
                if (!previousPeople.contains(person)) {
                    handlePersonEnters(room, person);
                }
            }

            for (String person : previousPeople) {
                if (!currentPeople.contains(person)) {
                    handlePersonLeaves(room, person);
                }
            }
        }
    }

    // ===== BIND / UNBIND =====

    public synchronized void bindPresenceSensor(PresenceSensor sensor, Map properties) {
        System.out.println("[PresenceTempManager] bind sensor " + sensor.getSerialNumber());
        sensor.addListener(this);
    }

    public synchronized void unbindPresenceSensor(PresenceSensor sensor, Map properties) {
        System.out.println("[PresenceTempManager] unbind sensor " + sensor.getSerialNumber());
        sensor.removeListener(this);
    }

    // ===== DEVICE LISTENER =====

    public void devicePropertyModified(GenericDevice device, String propertyName,
                                        Object oldValue, Object newValue) {

        PresenceSensor sensor = (PresenceSensor) device;
        String room = (String) sensor.getPropertyValue(LOCATION_PROPERTY_NAME);

        if (room == null || room.equals(LOCATION_UNKNOWN)) {
            return;
        }

        if (propertyName.equals(PresenceSensor.PRESENCE_SENSOR_SENSED_PRESENCE)) {
            if (personLocationService == null) {
                return;
            }

            Set<String> currentPeople = personLocationService.getPersonInZone(room);
            if (currentPeople == null) {
                currentPeople = new HashSet<String>();
            }

            Set<String> previousPeople = roomOccupants.containsKey(room)
                ? new HashSet<String>(roomOccupants.get(room))
                : new HashSet<String>();

            for (String person : currentPeople) {
                if (!previousPeople.contains(person)) {
                    handlePersonEnters(room, person);
                }
            }

            for (String person : previousPeople) {
                if (!currentPeople.contains(person)) {
                    handlePersonLeaves(room, person);
                }
            }
        }
    }

    // ===== LOGIQUE PRINCIPALE =====

    private void handlePersonEnters(String room, String personName) {
        if (!roomOccupants.containsKey(room)) {
            roomOccupants.put(room, new HashSet<String>());
        }
        roomOccupants.get(room).add(personName);

        System.out.println("[PresenceTempManager] " + personName + " entered " + room);

        double targetTemp = computeTargetTemperature(room);
        System.out.println("[PresenceTempManager] Setting " + room + " to " + targetTemp + "°C");

        if (temperatureConfig != null) {
            temperatureConfig.turnOn(room);
            temperatureConfig.setTargetedTemperature(room, targetTemp);
        }
    }

    private void handlePersonLeaves(String room, String personName) {
        if (roomOccupants.containsKey(room)) {
            roomOccupants.get(room).remove(personName);
        }

        System.out.println("[PresenceTempManager] " + personName + " left " + room);

        if (roomOccupants.get(room) == null || roomOccupants.get(room).isEmpty()) {
            System.out.println("[PresenceTempManager] " + room + " is empty. Turning off heater/cooler.");

            if (temperatureConfig != null) {
                temperatureConfig.turnOff(room);
            }
        } else {
            double targetTemp = computeTargetTemperature(room);
            System.out.println("[PresenceTempManager] Setting " + room + " to " + targetTemp + "°C");

            if (temperatureConfig != null) {
                temperatureConfig.setTargetedTemperature(room, targetTemp);
            }
        }
    }

    private double computeTargetTemperature(String room) {
        Set<String> people = roomOccupants.get(room);

        if (people == null || people.isEmpty()) {
            return defaultTemps.containsKey(room) ? defaultTemps.get(room) : 20.0;
        }

        double sum = 0;
        int count = 0;

        for (String person : people) {
            Map<String, Double> prefs = userPreferences.get(person);
            if (prefs != null && prefs.containsKey(room)) {
                sum += prefs.get(room);
                count++;
            }
        }

        if (count == 0) {
            return defaultTemps.containsKey(room) ? defaultTemps.get(room) : 20.0;
        }

        return sum / count;
    }

    // ===== MÉTHODES DEVICELISTENER OBLIGATOIRES =====

    public void deviceAdded(GenericDevice device) {}
    public void deviceRemoved(GenericDevice device) {}
    public void devicePropertyAdded(GenericDevice device, String propertyName) {}
    public void devicePropertyRemoved(GenericDevice device, String propertyName) {}
    public void deviceEvent(GenericDevice device, Object data) {}
}