package com.hrms.repository;

import com.hrms.domain.payroll.PayrollRule;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

public interface PayrollRuleRepository extends JpaRepository<PayrollRule, Long> {

    Optional<PayrollRule> findFirstByEffectiveFromLessThanEqualAndEffectiveToIsNullOrderByEffectiveFromDesc(LocalDate date);

    Optional<PayrollRule> findFirstByEffectiveFromLessThanEqualOrderByEffectiveFromDesc(LocalDate date);

    List<PayrollRule> findAllByOrderByEffectiveFromDescIdDesc();

    boolean existsByVersion(String version);

    @Query("select r from PayrollRule r where r.effectiveFrom <= :date "
            + "and (r.effectiveTo is null or r.effectiveTo >= :date) order by r.effectiveFrom desc")
    List<PayrollRule> findEffective(@Param("date") LocalDate date);
}
