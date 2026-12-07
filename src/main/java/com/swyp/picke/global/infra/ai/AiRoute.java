package com.swyp.picke.global.infra.ai;

/** 한 기능이 실제로 호출할 제공자·모델 */
public record AiRoute(AiFeature feature, String providerName, AiProperties.Provider provider, String model) {

    public String url(String path) {
        String base = provider.baseUrl();
        return (base.endsWith("/") ? base.substring(0, base.length() - 1) : base) + path;
    }
}
