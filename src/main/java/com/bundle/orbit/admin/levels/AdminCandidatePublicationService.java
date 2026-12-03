package com.bundle.orbit.admin.levels;

import com.bundle.orbit.level.LevelDocument;
import org.springframework.data.mongodb.MongoTransactionManager;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.server.ResponseStatusException;

@Service
public class AdminCandidatePublicationService {
    private final AdminStandbyLevelService standbys;
    private final AdminStandbyLevelRepository repository;
    private final AdminLevelPublicationService publication;
    private final TransactionTemplate transaction;

    public AdminCandidatePublicationService(AdminStandbyLevelService standbys,
            AdminStandbyLevelRepository repository,
            AdminLevelPublicationService publication,
            MongoTransactionManager transactionManager) {
        this.standbys = standbys;
        this.repository = repository;
        this.publication = publication;
        this.transaction = new TransactionTemplate(transactionManager);
    }

    public AdminLevelPublicationService.PublicationResult publishStandby(
            String date, boolean emergency, String standbyId) {
        if (standbyId == null || standbyId.isBlank()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "Aday kimliği zorunludur.");
        }
        return transaction.execute(status -> {
            LevelDocument standby = repository.findUndated(standbyId);
            if (standby == null) {
                throw new ResponseStatusException(HttpStatus.NOT_FOUND,
                        "Aday bulunamadı.");
            }
            if (standby.generation() != null
                    && standby.generation().targetDate() != null
                    && !standby.generation().targetDate().equals(date)) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                        "Adayın hedef tarihi yayın tarihiyle eşleşmiyor.");
            }
            if (standby.status() == LevelDocument.Status.DRAFT) {
                standbys.approve(standbyId);
            }
            return publication.publish(date, standby.langCode(), emergency,
                    "admin-panel", standbyId);
        });
    }

    public AdminLevelPublicationService.PublicationResult publish(
            String date, boolean emergency, CreateStandbyRequest candidate) {
        if (candidate == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "Yayın adayı zorunludur.");
        }
        LevelDocument.Generation generation = candidate.generation();
        if (generation != null && generation.targetDate() != null
                && !generation.targetDate().equals(date)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "Adayın hedef tarihi yayın tarihiyle eşleşmiyor.");
        }
        return transaction.execute(status -> {
            LevelDocument draft = standbys.create(candidate);
            standbys.approve(draft.id());
            return publication.publish(date, candidate.langCode(), emergency,
                    "admin-panel", draft.id());
        });
    }
}
