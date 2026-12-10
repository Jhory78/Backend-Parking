package com.parking.application.usecase;

import com.parking.application.port.in.DatabaseBackupUseCase;
import com.parking.application.port.in.RecordAuditEventUseCase;
import com.parking.application.port.out.DatabaseBackupPort;
import com.parking.domain.entity.AuditAction;
import com.parking.domain.entity.AuditEntityType;
import com.parking.domain.entity.AuditEvent;
import com.parking.domain.entity.DatabaseBackup;
import com.parking.domain.exception.BackupNotFoundException;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.nio.file.Path;

/**
 * Database backups (RF-54, RF-55). Creating, downloading and restoring a copy are recorded in the audit log.
 */
@Service
@RequiredArgsConstructor
public class BackupService implements DatabaseBackupUseCase {

    private final DatabaseBackupPort databaseBackup;
    private final RecordAuditEventUseCase auditLog;

    @Override
    public DatabaseBackup createBackup() {
        DatabaseBackup backup = databaseBackup.create();
        auditLog.record(AuditEvent.of(AuditAction.BACKUP_CREATED, AuditEntityType.BACKUP, backup.fileName())
                .after(AuditEvent.values("sizeBytes", backup.sizeBytes())));
        return backup;
    }

    /** Only used to download the copy, so it is audited as a download: the copy holds every account. */
    @Override
    public Path findBackup(String fileName) {
        Path backup = getBackupOrThrow(fileName);
        auditLog.record(AuditEvent.of(AuditAction.BACKUP_DOWNLOADED, AuditEntityType.BACKUP, fileName));
        return backup;
    }

    /**
     * Recorded after the restore: the copy replaces the audit log too, so the entries written
     * after the copy was made are lost, and this one is the first of the restored log.
     */
    @Override
    public void restoreBackup(String fileName) {
        databaseBackup.restore(getBackupOrThrow(fileName));
        auditLog.record(AuditEvent.of(AuditAction.BACKUP_RESTORED, AuditEntityType.BACKUP, fileName));
    }

    private Path getBackupOrThrow(String fileName) {
        return databaseBackup.find(fileName).orElseThrow(BackupNotFoundException::new);
    }
}
