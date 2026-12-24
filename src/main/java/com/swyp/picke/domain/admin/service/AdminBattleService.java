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
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

/** 홈에 보이는 내용을 바꾸는 작업은 끝난 뒤 홈 캐시를 지운다 (#811). */
@Service
@RequiredArgsConstructor
public class AdminBattleService {

    private final BattleService battleService;
    private final HomeCache homeCache;
    private final BattleScriptParseService battleScriptParseService;

    public AdminBattleParseResponse parseBattleScript(String rawText) {
        return battleScriptParseService.parse(rawText);
    }

    public AdminBattleDetailResponse createBattle(AdminBattleCreateRequest request, Long adminUserId) {
        AdminBattleDetailResponse response = battleService.createBattle(request, adminUserId);
        homeCache.evict();
        return response;
    }

    public AdminBattleDetailResponse getBattleDetail(Long battleId) {
        return battleService.getAdminBattleDetail(battleId);
    }

    public AdminBattleDetailResponse updateBattle(Long battleId, AdminBattleUpdateRequest request) {
        AdminBattleDetailResponse response = battleService.updateBattle(battleId, request);
        homeCache.evict();
        return response;
    }

    public AdminBattleDetailResponse updateClassSettings(Long battleId, AdminBattleClassSettingsRequest request) {
        AdminBattleDetailResponse response = battleService.updateClassSettings(battleId, request);
        homeCache.evict();
        return response;
    }

    public AdminBattleDetailResponse updateStatus(Long battleId, AdminBattleStatusRequest request) {
        AdminBattleDetailResponse response = battleService.updateStatus(battleId, request);
        homeCache.evict();
        return response;
    }

    public AdminBattleDeleteResponse deleteBattle(Long battleId) {
        AdminBattleDeleteResponse response = battleService.deleteBattle(battleId);
        homeCache.evict();
        return response;
    }

    public Object getBattles(int page, int size, String status) {
        return battleService.getBattles(page, size, status);
    }

    public void seedBattle(Long battleId, int botCount) {
        battleService.seedBattle(battleId, botCount);
    }
}