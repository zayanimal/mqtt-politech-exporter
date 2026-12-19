package ru.politech.pump.constant;

import lombok.experimental.UtilityClass;
import ru.politech.pump.dto.Metric;
import ru.politech.pump.dto.PumpStatus;

import java.util.List;

/** Описания gauge-метрик, извлекаемых из PumpStatus. */
@UtilityClass
public final class PumpMetricDefinitions {

    public static final List<Metric> METRICS = List.of(
        new Metric("pump_pressure_mpa", "Текущее давление, МПа (currentPressureMpa)", PumpStatus::currentPressureMpa),
        new Metric("pump_pressure_min", "Нижняя уставка давления (в единицах pressureUnits)", PumpStatus::pressureMin),
        new Metric("pump_pressure_max", "Верхняя уставка давления (в единицах pressureUnits)", PumpStatus::pressureMax),
        new Metric("pump_amperage", "Ток двигателя (currentAmperage)", PumpStatus::currentAmperage),
        new Metric("pump_water_value", "waterValue", PumpStatus::waterValue),
        new Metric("pump_instant_water_value", "instantWaterValue", PumpStatus::instantWaterValue),
        new Metric("pump_working_time", "pumpWorkingTime", PumpStatus::pumpWorkingTime),
        new Metric("pump_working", "1 если насос работает (isWorking)", s -> toDigit(s.isWorking())),
        new Metric("pump_leak", "1 если обнаружена протечка (isLeak)", s -> toDigit(s.isLeak())),
        new Metric("pump_enabled", "1 если контроллер включён (enabled)", s -> toDigit(s.enabled())),
        new Metric("pump_consumption_state", "consumptionState, 0/1", s -> toDigit(s.consumptionState())),
        new Metric("pump_error_code", "Код ошибки (errorCode), 0 = нет ошибки", PumpStatus::errorCode),
        new Metric("pump_levels", "levels", PumpStatus::levels),
        new Metric("pump_control_mode", "controlMode", PumpStatus::controlMode),
        new Metric("pump_device_reconnects", "Счётчик переподключений устройства (reconn)", PumpStatus::reconn),
        new Metric("pump_device_uptime_seconds", "Аптайм устройства, секунды (uptime)", PumpStatus::uptime),
        new Metric("pump_device_hs", "Поле hs из статуса", PumpStatus::hs),
        new Metric("pump_device_hmf", "Поле hmf из статуса", PumpStatus::hmf),
        new Metric("pump_device_hf", "Поле hf из статуса", PumpStatus::hf));

    private static Number toDigit(Boolean value) {
        return value == null ? null : (value ? 1 : 0);
    }
}
