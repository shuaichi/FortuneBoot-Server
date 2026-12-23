package com.fortuneboot.service.login.dto;

import com.fortuneboot.common.enums.dictionary.DictionaryData;
import java.util.List;
import java.util.Map;
import lombok.Data;

/**
 * @author valarchie
 */
@Data
public class ConfigDTO {

    private Boolean isCaptchaOn;

    private Boolean registerEnabled;

    private Map<String, List<DictionaryData>> dictionary;

    private Boolean passwordRsaTransportSupported;

    private String serverTimezone;

}
