import temperature.conf.TemperatureConfiguration;
import fr.liglab.adele.icasa.device.temperature.Cooler;
import fr.liglab.adele.icasa.device.temperature.Heater;
import fr.liglab.adele.icasa.device.temperature.Thermometer;

import java.util.*;

public class TemperatureControllerImpl implements TemperatureConfiguration {

	public static final String LOCATION_PROPERTY_NAME = "Location";

	private Map<String, Double> targetTemperatures;
	private Map<String, Boolean> roomEnabled;

	private Heater[] heaters;
	private Cooler[] coolers;
	private Thermometer[] thermometers;

	private Timer checkTimer;

	public TemperatureControllerImpl() {
	}

	// ===== LIFECYCLE =====

	public void start() {
		System.out.println("[TempController] Starting...");

		targetTemperatures = new HashMap<String, Double>();
		roomEnabled = new HashMap<String, Boolean>();

		targetTemperatures.put("bedroom", 20.0);
		targetTemperatures.put("livingroom", 18.0);
		targetTemperatures.put("kitchen", 15.0);
		targetTemperatures.put("bathroom", 23.0);

		for (String room : targetTemperatures.keySet()) {
			roomEnabled.put(room, false);
		}

		checkTimer = new Timer(true);
		checkTimer.scheduleAtFixedRate(new TimerTask() {
			@Override
			public void run() {
				adjustAllRooms();
			}
		}, 2000, 2000);
	}

	public void stop() {
		System.out.println("[TempController] Stopping...");
		if (checkTimer != null) {
			checkTimer.cancel();
		}
	}

	// ===== TEMPERATURE CONFIGURATION (service exposé) =====

	public void setTargetedTemperature(String room, double temperatureInCelsius) {
		targetTemperatures.put(room, temperatureInCelsius);
		System.out.println("[TempController] New target for " + room + " = " + temperatureInCelsius + "°C");
	}

	public double getTargetedTemperature(String room) {
		return targetTemperatures.containsKey(room) ? targetTemperatures.get(room) : 20.0;
	}

	public void turnOn(String room) {
		roomEnabled.put(room, true);
		System.out.println("[TempController] " + room + " → ON");
	}

	public void turnOff(String room) {
		roomEnabled.put(room, false);
		setPowerInRoom(room, 0.0, 0.0);
		System.out.println("[TempController] " + room + " → OFF (devices stopped)");
	}

	// ===== LOGIQUE DE CONTRÔLE =====

	private boolean hasDeviceInRoom(Heater[] devices, String room) {
		if (devices == null)
			return false;
		for (Heater h : devices) {
			if (room.equals(h.getPropertyValue(LOCATION_PROPERTY_NAME))) {
				return true;
			}
		}
		return false;
	}

	private boolean hasCoolerInRoom(Cooler[] devices, String room) {
		if (devices == null)
			return false;
		for (Cooler c : devices) {
			if (room.equals(c.getPropertyValue(LOCATION_PROPERTY_NAME))) {
				return true;
			}
		}
		return false;
	}

	private synchronized void adjustAllRooms() {
		if (thermometers == null || thermometers.length == 0) {
			return;
		}

		for (String room : targetTemperatures.keySet()) {
			if (!roomEnabled.containsKey(room) || !roomEnabled.get(room)) {
				continue;
			}

			double currentTempKelvin = getAverageTemp(room);
			if (currentTempKelvin < 0) {
				continue;
			}

			double currentTempCelsius = currentTempKelvin - 273.15;
			double targetTempCelsius = targetTemperatures.get(room);
			double diff = targetTempCelsius - currentTempCelsius;

			boolean hasHeater = hasDeviceInRoom(heaters, room);
			boolean hasCooler = hasCoolerInRoom(coolers, room);

			if (diff > 0.5 && hasHeater) {
				double power = Math.min(0.05, Math.abs(diff) / 50.0);
				setPowerInRoom(room, power, 0.0);
				System.out.println("[TempController] " + room + ": " + String.format("%.1f", currentTempCelsius)
						+ "°C → target " + String.format("%.1f", targetTempCelsius) + "°C | HEATING power="
						+ String.format("%.2f", power));
			} else if (diff < -0.5 && hasCooler) {
				double power = Math.min(0.05, Math.abs(diff) / 50.0);
				setPowerInRoom(room, 0.0, power);
				System.out.println("[TempController] " + room + ": " + String.format("%.1f", currentTempCelsius)
						+ "°C → target " + String.format("%.1f", targetTempCelsius) + "°C | COOLING power="
						+ String.format("%.2f", power));
			} else if (diff > 0.5 && !hasHeater) {
				System.out.println("[TempController] " + room + ": " + String.format("%.1f", currentTempCelsius)
						+ "°C → target " + String.format("%.1f", targetTempCelsius) + "°C | NO HEATER available");
			} else if (diff < -0.5 && !hasCooler) {
				System.out.println("[TempController] " + room + ": " + String.format("%.1f", currentTempCelsius)
						+ "°C → target " + String.format("%.1f", targetTempCelsius) + "°C | NO COOLER available");
			} else {
				setPowerInRoom(room, 0.0, 0.0);
				System.out.println("[TempController] " + room + ": " + String.format("%.1f", currentTempCelsius)
						+ "°C → target " + String.format("%.1f", targetTempCelsius) + "°C | OK");
			}
		}
	}

	private double getAverageTemp(String room) {
		if (thermometers == null)
			return -1;
		double sum = 0;
		int count = 0;
		for (Thermometer t : thermometers) {
			String loc = (String) t.getPropertyValue(LOCATION_PROPERTY_NAME);
			if (room.equals(loc)) {
				sum += t.getTemperature();
				count++;
			}
		}
		return count > 0 ? sum / count : -1;
	}

	private void setPowerInRoom(String room, double heaterPower, double coolerPower) {
		if (heaters != null) {
			for (Heater h : heaters) {
				if (room.equals(h.getPropertyValue(LOCATION_PROPERTY_NAME))) {
					h.setPowerLevel(heaterPower);
				}
			}
		}
		if (coolers != null) {
			for (Cooler c : coolers) {
				if (room.equals(c.getPropertyValue(LOCATION_PROPERTY_NAME))) {
					c.setPowerLevel(coolerPower);
				}
			}
		}
	}

	// ===== BIND / UNBIND =====

	public void bindHeater(Heater h, Map p) {
		System.out.println("[TempController] bind heater " + h.getSerialNumber());
	}

	public void unbindHeater(Heater h, Map p) {
	}

	public void bindCooler(Cooler c, Map p) {
		System.out.println("[TempController] bind cooler " + c.getSerialNumber());
	}

	public void unbindCooler(Cooler c, Map p) {
	}

	public void bindThermometer(Thermometer t, Map p) {
		System.out.println("[TempController] bind thermometer " + t.getSerialNumber());
	}

	public void unbindThermometer(Thermometer t, Map p) {
	}
}