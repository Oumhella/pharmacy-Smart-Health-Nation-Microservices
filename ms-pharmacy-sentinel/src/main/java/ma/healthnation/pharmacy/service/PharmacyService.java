package ma.healthnation.pharmacy.service;

import java.util.List;
import java.util.Locale;
import java.util.Map;

import ma.healthnation.pharmacy.dto.PharmacyDto;
import ma.healthnation.pharmacy.entity.PharmacyEntity;
import ma.healthnation.pharmacy.entity.PharmacySector;
import ma.healthnation.pharmacy.repository.PharmacyRepository;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

@Service
public class PharmacyService {
    /**
     * Citizen's private-pharmacy form uses its own demo identifiers. Translate
     * those identifiers to the canonical Sentinel territory codes at the
     * integration boundary so approved offices keep the same codes as the
     * rest of the pharmacy registry.
     */
    private static final Map<TerritoryPair, TerritoryPair> CITIZEN_TERRITORY_CODES = Map.of(
            new TerritoryPair("RABAT_SALE_KENITRA", "RABAT"),
            new TerritoryPair("RABAT-SALE-KENITRA", "RAB"),
            new TerritoryPair("RABAT_SALE_KENITRA", "SALE"),
            new TerritoryPair("RABAT-SALE-KENITRA", "SALE"),
            new TerritoryPair("TANGER_TETOUAN_AL_HOCEIMA", "TETOUAN"),
            new TerritoryPair("TANGER-TETOUAN-AL-HOCEIMA", "TET"),
            new TerritoryPair("CASABLANCA_SETAT", "CASABLANCA"),
            new TerritoryPair("CASABLANCA-SETTAT", "CAS")
    );

    private final PharmacyRepository repository;

    public PharmacyService(PharmacyRepository repository) {
        this.repository = repository;
    }

    public List<PharmacyEntity> list(String query, String province, String region, Boolean active,
                                     PharmacySector sector) {
        return repository.findAll(query == null ? "" : query.strip(), normalizeFilter(province),
                normalizeFilter(region), active, sector);
    }

    public List<PharmacyEntity> list(String query, String province, String region, Boolean active) {
        return repository.findAll(query == null ? "" : query.strip(), normalizeFilter(province),
                normalizeFilter(region), active);
    }

    public PharmacyEntity find(String code) {
        return repository.findByCode(normalize(code)).orElseThrow(PharmacyService::notFound);
    }

    public PharmacyEntity update(String code, PharmacyDto request) {
        if (!normalize(code).equals(normalize(request.code()))) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Le code officine est immuable.");
        }
        PharmacyEntity current = find(code);
        if (request.sector() != null && request.sector() != current.sector()) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Le secteur d'une pharmacie est immuable.");
        }
        return repository.update(toOffice(request, current.sector())).orElseThrow(PharmacyService::notFound);
    }

    public PharmacyEntity deactivate(String code) {
        return repository.setActive(normalize(code), false).orElseThrow(PharmacyService::notFound);
    }

    public PharmacyEntity reactivate(String code) {
        return repository.setActive(normalize(code), true).orElseThrow(PharmacyService::notFound);
    }

    public List<ma.healthnation.pharmacy.repository.PharmacyRepository.Territory> territories() {
        return repository.territories();
    }

    public PharmacyEntity create(PharmacyDto request) {
        PharmacyEntity office = toOffice(request, request.sector() == null ? PharmacySector.PRIVATE : request.sector());
        if (!repository.insert(office)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Ce code officine existe déjà.");
        }
        return office;
    }

    public PharmacyEntity createPublic(PharmacyDto request) {
        PharmacyEntity office = toOffice(request, PharmacySector.PUBLIC);
        if (!repository.insert(office)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Ce code pharmacie existe déjà.");
        }
        return office;
    }

    public PharmacyEntity createPrivate(PharmacyDto request) {
        PharmacyEntity office = toOffice(request, PharmacySector.PRIVATE, true);
        if (!repository.insert(office)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Ce code officine existe dÃ©jÃ .");
        }
        return office;
    }

    public PharmacyEntity requirePublic(String code) {
        PharmacyEntity office = find(code);
        if (office.sector() != PharmacySector.PUBLIC) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN,
                    "Les fiches privées ne sont pas accessibles dans la surveillance nominative.");
        }
        return office;
    }

    public PharmacySector sector(String code) {
        return repository.findSector(normalize(code)).orElseThrow(PharmacyService::notFound);
    }

    private PharmacyEntity toOffice(PharmacyDto request, PharmacySector sector) {
        return toOffice(request, sector, false);
    }

    private PharmacyEntity toOffice(PharmacyDto request, PharmacySector sector,
                                   boolean acceptCitizenTerritoryCodes) {
        String region = normalize(request.regionCode());
        String province = normalize(request.provinceCode());
        if (acceptCitizenTerritoryCodes) {
            TerritoryPair submitted = new TerritoryPair(region, province);
            TerritoryPair canonical = CITIZEN_TERRITORY_CODES.get(submitted);
            if (canonical != null) {
                region = canonical.regionCode();
                province = canonical.provinceCode();
            }
        }
        if (!repository.provinceBelongsToRegion(province, region)) {
            throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY,
                    "La province ne correspond pas à une région du référentiel territorial.");
        }
        return new PharmacyEntity(normalize(request.code()), request.name().strip(), request.address().strip(),
                region, province, request.communeCode(), request.phone(), true,
                request.latitude(), request.longitude(), sector);
    }

    private static String normalize(String value) {
        return value.strip().toUpperCase(Locale.ROOT);
    }

    private static String normalizeFilter(String value) {
        return value == null || value.isBlank() ? null : normalize(value);
    }

    private record TerritoryPair(String regionCode, String provinceCode) {}

    private static ResponseStatusException notFound() {
        return new ResponseStatusException(HttpStatus.NOT_FOUND, "Officine introuvable.");
    }
}
