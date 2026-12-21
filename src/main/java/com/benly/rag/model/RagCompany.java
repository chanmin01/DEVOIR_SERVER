package com.benly.rag.model;

import lombok.Getter;
import lombok.RequiredArgsConstructor;

import java.util.Set;

@Getter
@RequiredArgsConstructor
public enum RagCompany {

    SAMSUNG_ELECTRONICS(
            "samsung-electronics",
            "삼성전자",
            Set.of("삼성전자"),
            Set.of("samsung.com", "samsungcareers.com")
    ),

    SK_HYNIX(
            "sk-hynix",
            "SK하이닉스",
            Set.of("sk하이닉스"),
            Set.of("skhynix.com")
    ),

    HYUNDAI_MOTOR(
            "hyundai-motor",
            "현대자동차",
            Set.of("현대자동차"),
            Set.of("hyundai.com")
    ),

    KB_BANK(
            "kb-bank",
            "KB국민은행",
            Set.of("kb국민은행", "국민은행"),
            Set.of("kbstar.com")
    ),

    SHINHAN_BANK(
            "shinhan-bank",
            "신한은행",
            Set.of("신한은행"),
            Set.of("shinhan.com")
    ),

    MIRAE_ASSET_SECURITIES(
            "mirae-asset-securities",
            "미래에셋증권",
            Set.of("미래에셋증권"),
            Set.of("securities.miraeasset.com")
    ),

    KOREA_INVESTMENT_SECURITIES(
            "korea-investment-securities",
            "한국투자증권",
            Set.of("한국투자증권"),
            Set.of("truefriend.com")
    ),

    NAVER(
            "naver",
            "네이버",
            Set.of("네이버", "naver"),
            Set.of("navercorp.com")
    ),

    KAKAO(
            "kakao",
            "카카오",
            Set.of("카카오"),
            Set.of("kakaocorp.com")
    ),

    COUPANG(
            "coupang",
            "쿠팡",
            Set.of("쿠팡"),
            Set.of("aboutcoupang.com", "coupang.jobs")
    );

    private final String configKey;
    private final String displayName;
    private final Set<String> normalizedNames;
    private final Set<String> allowedDomains;
}