package ru.mcs.genus.security;

import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import ru.mcs.genus.schema.AdminRepository;

@Service
public class BootstrapService {

    private final AppUserRepository users;
    private final TreeRepository trees;
    private final AdminRepository admins;
    private final PasswordEncoder encoder;

    public BootstrapService(AppUserRepository users, TreeRepository trees, AdminRepository admins,
                            PasswordEncoder encoder) {
        this.users = users;
        this.trees = trees;
        this.admins = admins;
        this.encoder = encoder;
    }

    /** Создаёт первого администратора и семейный архив, если пользователей ещё нет. */
    @Transactional
    public boolean ensureAdmin(int orgId, String email, String password) {
        if (users.count(orgId) > 0) {
            return false;
        }
        var userId = users.insert(orgId, email, "Admin", encoder.encode(password));
        admins.setAdmin(userId, true);
        int treeId = trees.insertTree(orgId, "Main", userId);
        trees.addMember(treeId, userId, "OWNER");
        return true;
    }
}
