package ma.smarthealth.g5.discharge.repository;

import ma.smarthealth.g5.discharge.domain.DischargeInvoice;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface DischargeInvoiceRepository extends JpaRepository<DischargeInvoice, Long> {

    @EntityGraph(attributePaths = "lines")
    Optional<DischargeInvoice> findByDischargeId(Long dischargeId);

    @EntityGraph(attributePaths = "lines")
    List<DischargeInvoice> findByHospitalIdOrderByIssuedAtDesc(String hospitalId);

    @Override
    @EntityGraph(attributePaths = "lines")
    Optional<DischargeInvoice> findById(Long id);

    boolean existsByDischargeId(Long dischargeId);
}
