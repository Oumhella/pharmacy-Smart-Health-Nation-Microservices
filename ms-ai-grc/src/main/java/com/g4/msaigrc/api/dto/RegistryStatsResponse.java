package com.g4.msaigrc.api.dto;

public record RegistryStatsResponse(long registeredAis, long lowRisk, long mediumRisk, long highRisk,
                                    long publicSectorAis) { }
