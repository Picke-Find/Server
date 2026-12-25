package com.swyp.picke.architecture;

import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.classes;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;

import com.tngtech.archunit.core.domain.Dependency;
import com.tngtech.archunit.core.domain.JavaClass;
import com.tngtech.archunit.core.importer.ImportOption;
import com.tngtech.archunit.junit.AnalyzeClasses;
import com.tngtech.archunit.junit.ArchTest;
import com.tngtech.archunit.lang.ArchCondition;
import com.tngtech.archunit.lang.ArchRule;
import com.tngtech.archunit.lang.ConditionEvents;
import com.tngtech.archunit.lang.SimpleConditionEvent;
import com.tngtech.archunit.library.freeze.FreezingArchRule;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 도메인 경계와 레이어 규칙.
 *
 * <p>기존 위반은 {@code src/test/resources/archunit_store} 에 기준선으로 묶여 있어 실패하지 않고,
 * 새로 생기는 위반만 실패한다. 위반을 고치면 기준선에서도 자동으로 빠진다.
 */
@AnalyzeClasses(packages = "com.swyp.picke", importOptions = ImportOption.DoNotIncludeTests.class)
class DomainBoundaryArchTest {

    private static final String ROOT = "com.swyp.picke";
    private static final String DOMAIN = ROOT + ".domain";
    private static final Pattern DOMAIN_NAME = Pattern.compile("^" + Pattern.quote(DOMAIN) + "\\.([a-z]+)(\\..*)?$");

    /** 규칙 1. 일반 도메인은 admin 을 참조하지 않는다. 의존 방향은 admin → 도메인만 허용한다. */
    @ArchTest
    static final ArchRule 일반_도메인은_admin_에_의존하지_않는다 = FreezingArchRule.freeze(
            noClasses()
                    .that().resideInAPackage(DOMAIN + "..")
                    .and().resideOutsideOfPackage(DOMAIN + ".admin..")
                    .should().dependOnClassesThat().resideInAPackage(DOMAIN + ".admin..")
                    .because("관리자 기능이 일반 도메인을 쓰는 방향만 허용한다. 공통 DTO 는 해당 도메인으로 옮긴다"));

    /** 규칙 2. 다른 도메인의 Repository 를 직접 쓰지 않고, 그 도메인의 Service 를 거친다. admin 도 예외가 아니다. */
    @ArchTest
    static final ArchRule 다른_도메인의_repository_를_직접_쓰지_않는다 = FreezingArchRule.freeze(
            classes()
                    .that().resideInAPackage(DOMAIN + "..")
                    .should(notDependOnRepositoryOfOtherDomain())
                    .because("다른 도메인의 데이터는 그 도메인의 Service(조회 서비스)로만 읽고 쓴다"));

    /**
     * 규칙 3. 두 도메인이 서로를 참조하지 않는다(A → B 이면서 B → A 금지).
     *
     * <p>ArchUnit 의 slices().beFreeOfCycles() 는 순환을 최대 100개까지만 찾고 메시지가 길어 기준선으로 쓰기 어려워,
     * 양방향 도메인 쌍 단위로 위반을 낸다. 세 도메인 이상이 도는 순환은 잡지 않는다.
     */
    @ArchTest
    static final ArchRule 도메인끼리_양방향으로_의존하지_않는다 = FreezingArchRule.freeze(
            classes()
                    .that().resideInAPackage(DOMAIN + "..")
                    .should(notFormBidirectionalDomainDependency()));

    /** 규칙 4-1. Controller 는 Repository 를 직접 쓰지 않는다. */
    @ArchTest
    static final ArchRule controller_는_repository_를_직접_쓰지_않는다 = FreezingArchRule.freeze(
            noClasses()
                    .that().resideInAPackage("..controller..")
                    .should().dependOnClassesThat().resideInAPackage("..repository.."));

    /** 규칙 4-2. Service·Repository·Entity 는 Controller 를 참조하지 않는다. */
    @ArchTest
    static final ArchRule 하위_레이어는_controller_에_의존하지_않는다 = FreezingArchRule.freeze(
            noClasses()
                    .that().resideInAnyPackage("..service..", "..repository..", "..entity..")
                    .should().dependOnClassesThat().resideInAPackage("..controller.."));

    /** 규칙 4-3. Entity 는 Service·Repository·DTO 를 참조하지 않는다. */
    @ArchTest
    static final ArchRule entity_는_service_repository_dto_에_의존하지_않는다 = FreezingArchRule.freeze(
            noClasses()
                    .that().resideInAPackage("..entity..")
                    .should().dependOnClassesThat().resideInAnyPackage("..service..", "..repository..", "..dto.."));

    /** 규칙 5. global 의 공통 코드(common, util)는 도메인을 모른다. */
    @ArchTest
    static final ArchRule global_공통_코드는_도메인에_의존하지_않는다 = FreezingArchRule.freeze(
            noClasses()
                    .that().resideInAnyPackage(ROOT + ".global.common..", ROOT + ".global.util..")
                    .should().dependOnClassesThat().resideInAPackage(DOMAIN + ".."));

    private static ArchCondition<JavaClass> notDependOnRepositoryOfOtherDomain() {
        return new ArchCondition<>("not depend on repositories of other domains") {
            @Override
            public void check(JavaClass origin, ConditionEvents events) {
                Optional<String> originDomain = domainOf(origin);
                if (originDomain.isEmpty()) {
                    return;
                }
                for (Dependency dependency : origin.getDirectDependenciesFromSelf()) {
                    JavaClass target = dependency.getTargetClass();
                    Optional<String> targetDomain = domainOf(target);
                    boolean crossDomainRepository = targetDomain.isPresent()
                            && !targetDomain.get().equals(originDomain.get())
                            && target.getPackageName().contains(".repository");
                    if (crossDomainRepository) {
                        events.add(SimpleConditionEvent.violated(dependency, dependency.getDescription()));
                    }
                }
            }
        };
    }

    private static ArchCondition<JavaClass> notFormBidirectionalDomainDependency() {
        return new ArchCondition<>("not form bidirectional dependencies between domains") {
            /** 도메인 → 그 도메인이 참조하는 다른 도메인들 */
            private final Map<String, Set<String>> edges = new TreeMap<>();

            @Override
            public void check(JavaClass origin, ConditionEvents events) {
                domainOf(origin).ifPresent(from -> origin.getDirectDependenciesFromSelf().stream()
                        .map(dependency -> domainOf(dependency.getTargetClass()))
                        .flatMap(Optional::stream)
                        .filter(to -> !to.equals(from))
                        .forEach(to -> edges.computeIfAbsent(from, key -> new TreeSet<>()).add(to)));
            }

            @Override
            public void finish(ConditionEvents events) {
                edges.forEach((from, targets) -> targets.stream()
                        .filter(to -> from.compareTo(to) < 0)
                        .filter(to -> edges.getOrDefault(to, Set.of()).contains(from))
                        .forEach(to -> events.add(SimpleConditionEvent.violated(
                                from + "<->" + to, "도메인 양방향 의존: " + from + " <-> " + to))));
                edges.clear();
            }
        };
    }

    private static Optional<String> domainOf(JavaClass javaClass) {
        Matcher matcher = DOMAIN_NAME.matcher(javaClass.getPackageName());
        return matcher.matches() ? Optional.of(matcher.group(1)) : Optional.empty();
    }
}
