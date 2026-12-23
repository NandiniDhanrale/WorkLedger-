package com.workledger.policy;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

public interface WorkPolicyRepository extends JpaRepository<WorkPolicy, Long> {

    Optional<WorkPolicy> findByName(String name);

    boolean existsByName(String name);
}
