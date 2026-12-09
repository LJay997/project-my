package com.qq.ijay997.mp.dto;

import lombok.Data;

@Data
public class CacheExperimentResult {

    private Long id;

    private boolean sameSession;

    private boolean sameReference;

    private String firstObjectId;

    private String secondObjectId;

    private String firstCaller;

    private String secondCaller;
}
