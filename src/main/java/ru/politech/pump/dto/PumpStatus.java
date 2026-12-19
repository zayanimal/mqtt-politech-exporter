package ru.politech.pump.dto;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;

/** Payload топика /dev/{user}/{device}/status/ . Неизвестные поля игнорируются. */
@JsonIgnoreProperties(ignoreUnknown = true)
public record PumpStatus(
    String uuid,
    Integer type,
    @JsonProperty("fw_ver") String fwVer,
    Integer controlMode,
    Integer pressureUnits,
    Double pressureMin,
    Double pressureMax,
    Double currentPressureMpa,
    Double waterValue,
    Double instantWaterValue,
    Boolean consumptionState,
    Double pumpWorkingTime,
    @JsonProperty("isLeak") Boolean isLeak,
    @JsonProperty("isWorking") Boolean isWorking,
    Double currentAmperage,
    Integer levels,
    Integer errorCode,
    Boolean enabled,
    Long reconn,
    Long uptime,
    Long hs,
    Long hmf,
    Long hf
) {}
