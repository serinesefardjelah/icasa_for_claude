package temperature.conf;

public interface TemperatureConfiguration {
    void setTargetedTemperature(String room, double temperatureInCelsius);
    double getTargetedTemperature(String room);
    void turnOn(String room);
    void turnOff(String room);
}