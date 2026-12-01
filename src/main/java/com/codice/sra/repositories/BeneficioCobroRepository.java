package com.codice.sra.repositories;

import com.codice.sra.models.BeneficioCobro;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface BeneficioCobroRepository extends JpaRepository<BeneficioCobro, Long> {
    List<BeneficioCobro> findByBeneficio_IdBeneficio(Long idBeneficio);
}
