package emu.grasscutter.game.mail;

import emu.grasscutter.Grasscutter;
import emu.grasscutter.database.DatabaseHelper;
import emu.grasscutter.game.player.*;
import emu.grasscutter.net.proto.RetcodeOuterClass.Retcode;
import emu.grasscutter.server.event.player.PlayerReceiveMailEvent;
import emu.grasscutter.server.packet.send.*;
import java.util.*;
import org.bson.types.ObjectId;

public class MailHandler extends BasePlayerManager {
    private final List<Mail> mail;
    private final Map<Mail, Integer> clientMailIds = new IdentityHashMap<>();
    private int nextClientMailId = 1;

    public MailHandler(Player player) {
        super(player);

        this.mail = new ArrayList<>();
    }

    public List<Mail> getMail() {
        return mail;
    }

    // ---------------------MAIL------------------------

    public void sendMail(Mail message) {
        // Call mail receive event.
        PlayerReceiveMailEvent event = new PlayerReceiveMailEvent(this.getPlayer(), message);
        event.call();
        if (event.isCanceled()) return;
        message = event.getMessage();

        message.setOwnerUid(this.getPlayer().getUid());
        message.save();

        synchronized (player) {
            this.mail.add(message);
            if (player.isOnline()) {
                player.sendPacket(new PacketMailChangeNotify(player, message));
            }
        }

        Grasscutter.getLogger()
                .debug(
                        "Mail sent to user ["
                                + this.getPlayer().getUid()
                                + ":"
                                + this.getPlayer().getNickname()
                                + "]!");
    }

    public boolean deleteMail(int mailId) {
        synchronized (player) {
            Mail message = getMailById(mailId);
            if (message == null || SystemMailHelper.isProtected(message)) return false;
            removeEntry(mailId);
            message.expireTime = 0;
            message.save();
            return true;
        }
    }

    public void deleteMail(List<Integer> internalIndexes) {
        synchronized (player) {
            var sorted = new ArrayList<>(new LinkedHashSet<>(internalIndexes));
            sorted.sort(Comparator.reverseOrder());
            var deletedClientIds = new ArrayList<Integer>();
            boolean protectedMail = false;
            for (int index : sorted) {
                Mail message = getMailById(index);
                if (message == null) continue;
                if (SystemMailHelper.isProtected(message)) {
                    protectedMail = true;
                    continue;
                }
                int clientId = getClientMailId(message);
                if (deleteMail(index)) deletedClientIds.add(clientId);
            }
            Retcode result =
                    deletedClientIds.isEmpty() && protectedMail
                            ? Retcode.RET_FAIL
                            : Retcode.RET_SUCC;
            player.getSession().send(new PacketDelMailRsp(player, deletedClientIds, result));
            if (!deletedClientIds.isEmpty()) {
                player.getSession()
                        .send(new PacketMailChangeNotify(player, null, deletedClientIds));
            }
        }
    }

    private int removeEntry(int index) {
        Mail message = mail.get(index);
        int clientId = getClientMailId(message);
        mail.remove(index);
        clientMailIds.remove(message);
        return clientId;
    }

    /** Removes the cached copy after an operator deletes this persisted message. */
    int removeLoadedMail(ObjectId objectId) {
        if (objectId == null) return 0;
        synchronized (player) {
            for (int i = 0; i < mail.size(); i++) {
                if (objectId.equals(mail.get(i).getId())) return removeEntry(i);
            }
            return 0;
        }
    }

    public Mail getMailById(int index) {
        synchronized (player) {
            if (index < 0 || index >= mail.size()) return null;
            return mail.get(index);
        }
    }

    public int toClientMailId(int internalIndex) {
        synchronized (player) {
            return getClientMailId(getMailById(internalIndex));
        }
    }

    public int getClientMailId(Mail message) {
        if (message == null) return 0;
        synchronized (player) {
            Integer id = clientMailIds.get(message);
            if (id != null) return id;
            assignClientMailIds();
            return clientMailIds.getOrDefault(message, 0);
        }
    }

    public int toInternalMailIndex(int clientMailId) {
        if (clientMailId <= 0) return -1;
        synchronized (player) {
            assignClientMailIds();
            for (int i = 0; i < mail.size(); i++) {
                if (clientMailIds.get(mail.get(i)) == clientMailId) return i;
            }
            return -1;
        }
    }

    private void assignClientMailIds() {
        // A compacted list index can change while a mail operation is already in flight.
        for (Mail message : mail) {
            clientMailIds.computeIfAbsent(message, ignored -> nextClientMailId++);
        }
    }

    public int getMailIndex(Mail message) {
        synchronized (player) {
            return mail.indexOf(message);
        }
    }

    public boolean replaceMailByIndex(int index, Mail message) {
        synchronized (player) {
            Mail previous = getMailById(index);
            if (previous == null) return false;
            if (previous != message) {
                int existingId = getClientMailId(previous);
                mail.set(index, message);
                clientMailIds.remove(previous);
                clientMailIds.put(message, existingId);
            }
            message.save();
            return true;
        }
    }

    public void loadFromDatabase() {
        List<Mail> mailList = DatabaseHelper.getAllMail(player);
        synchronized (player) {
            mail.addAll(mailList);
        }
    }
}
