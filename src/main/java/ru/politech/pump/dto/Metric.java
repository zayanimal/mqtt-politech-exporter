package ru.politech.pump.dto;

import java.util.function.Function;

public record Metric(String name, String help, Function<PumpStatus, Number> value) {}
