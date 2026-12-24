package com.swyp.picke.domain.admin.service;

import com.swyp.picke.domain.admin.dto.battle.request.AdminBattleClassSettingsRequest;
import com.swyp.picke.domain.admin.dto.battle.request.AdminBattleCreateRequest;
import com.swyp.picke.domain.admin.dto.battle.request.AdminBattleStatusRequest;
import com.swyp.picke.domain.admin.dto.battle.request.AdminBattleUpdateRequest;
import com.swyp.picke.domain.admin.dto.battle.response.AdminBattleDeleteResponse;
import com.swyp.picke.domain.admin.dto.battle.response.AdminBattleDetailResponse;
import com.swyp.picke.domain.battle.dto.parse.AdminBattleParseResponse;
import com.swyp.picke.domain.battle.service.BattleScriptParseService;
import com.swyp.picke.domain.battle.service.BattleService;
import com.swyp.picke.domain.home.service.HomeCache;
import com.swyp.picke.domain.recommendation.service.PopularBattleCache;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

/** 홈·추천에 보이는 내용을 바꾸는 작업은 끝난 뒤 홈 캐시(#811)와 추천 인기 후보 캐시(#812)를 지운다. */
@Service
@RequiredArgsConstructor
public class AdminBattleService {

    private final BattleService battleService;
    private final HomeCache homeCache;
    private final PopularBattleCache popularBattleCache;
    private final BattleScriptParseService battleScriptParseService;

    public AdminBattleParseResponse parseBattleScript(String rawText) {
        return battleScriptParseService.parse(rawText);
    }

    public AdminBattleDetailResponse createBattle(AdminBattleCreateRequest request, Long adminUserId) {
        AdminBattleDetailResponse response = battleService.createBattle(request, adminUserId);
        homeCache.evict();
        popularBattleCache.evict();
        return response;
    }

    public AdminBattleDetailResponse getBattleDetail(Long battleId) {
        return battleService.getAdminBattleDetail(battleId);
    }

    public AdminBattleDetailResponse updateBattle(Long battleId, AdminBattleUpdateRequest request) {
        AdminBattleDetailResponse response = battleService.updateBattle(battleId, request);
        homeCache.evict();
        popularBattleCache.evict();
        return response;
    }

    public AdminBattleDetailResponse updateClassSettings(Long battleId, AdminBattleClassSettingsRequest request) {
        AdminBattleDetailResponse response = battleService.updateClassSettings(battleId, request);
        homeCache.evict();
        popularBattleCache.evict();
        return response;
    }

    public AdminBattleDetailResponse updateStatus(Long battleId, AdminBattleStatusRequest request) {
        AdminBattleDetailResponse response = battleService.updateStatus(battleId, request);
        homeCache.evict();
        popularBattleCache.evict();
        return response;
    }

    public AdminBattleDeleteResponse deleteBattle(Long battleId) {
        AdminBattleDeleteResponse response = battleService.deleteBattle(battleId);
        homeCache.evict();
        popularBattleCache.evict();
        return response;
    }

    public Object getBattles(int page, int size, String status) {
        return battleService.getBattles(page, size, status);
    }

    public void seedBattle(Long battleId, int botCount) {
        battleService.seedBattle(battleId, botCount);
    }
}