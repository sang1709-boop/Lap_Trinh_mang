package vn.ktd.taskhub.client;

import com.google.gson.JsonObject;
import java.awt.*;
import java.awt.image.BufferedImage;
import java.io.*;
import java.nio.file.*;
import java.util.Base64;
import java.util.concurrent.ExecutionException;
import javax.imageio.ImageIO;
import javax.swing.*;
import vn.ktd.taskhub.client.feature.TeamPanel;
import vn.ktd.taskhub.shared.dto.task.TaskRules;

final class EvidenceViewer {
    private final Component parent;
    private final TeamPanel.Caller api;
    private final JsonObject task;

    EvidenceViewer(Component parent, TeamPanel.Caller api, JsonObject task) {
        this.parent = parent;
        this.api = api;
        this.task = task;
    }

    void select(JsonObject row, boolean open) {
        if (row == null || !row.has("slot_no") || row.get("slot_no").isJsonNull()) {
            JOptionPane.showMessageDialog(parent, "Hãy chọn một tệp minh chứng.");
            return;
        }
        String raw = row.get("file_name").getAsString().replace((char)92, '/');
        String name = raw.substring(raw.lastIndexOf('/') + 1);
        var args = task.deepCopy();
        args.add("submissionId", row.get("submission_id"));
        args.add("slot", row.get("slot_no"));
        Path destination = null;
        if (!open) {
            var chooser = new JFileChooser();
            chooser.setSelectedFile(new File(name));
            if (chooser.showSaveDialog(parent) != JFileChooser.APPROVE_OPTION) return;
            destination = chooser.getSelectedFile().toPath().toAbsolutePath();
            if (Files.exists(destination) && JOptionPane.showConfirmDialog(parent,
                    "Ghi đè tệp đã có?", "Tải minh chứng", JOptionPane.YES_NO_OPTION) != JOptionPane.YES_OPTION) return;
        }
        read(args, new ByteArrayOutputStream(), name, destination);
    }

    private void read(JsonObject args, ByteArrayOutputStream buffer, String name, Path destination) {
        args.addProperty("offset", buffer.size());
        api.send("EVIDENCE_DOWNLOAD_CHUNK", args, reply -> {
            byte[] chunk = Base64.getDecoder().decode(reply.get("content").getAsString());
            long size = reply.get("size").getAsLong();
            if (chunk.length == 0 || size > TaskRules.MAX_EVIDENCE_FILE_BYTES || buffer.size() + chunk.length > size) {
                JOptionPane.showMessageDialog(parent, "Dữ liệu tệp minh chứng không hợp lệ.");
                return;
            }
            buffer.writeBytes(chunk);
            if (buffer.size() < size) read(args, buffer, name, destination);
            else finish(buffer.toByteArray(), name, destination);
        });
    }

    private void finish(byte[] bytes, String name, Path destination) {
        new SwingWorker<BufferedImage, Void>() {
            protected BufferedImage doInBackground() throws IOException {
                if (destination != null) {
                    Path tmp = Files.createTempFile(destination.getParent(), ".taskhub-", ".part");
                    try {
                        Files.write(tmp, bytes);
                        Files.move(tmp, destination, StandardCopyOption.REPLACE_EXISTING);
                    } finally {
                        Files.deleteIfExists(tmp);
                    }
                    return null;
                }
                String ext = TaskRules.fileExtension(name);
                if (java.util.Set.of("png", "jpg", "jpeg").contains(ext)) {
                    try (var input = ImageIO.createImageInputStream(new ByteArrayInputStream(bytes))) {
                        var readers = ImageIO.getImageReaders(input);
                        if (!readers.hasNext()) throw new IOException("Ảnh không hợp lệ.");
                        var reader = readers.next();
                        try {
                            reader.setInput(input);
                            var param = reader.getDefaultReadParam();
                            int step = Math.max(1, (int)Math.ceil(Math.max(reader.getWidth(0) / 1400.0, reader.getHeight(0) / 1000.0)));
                            param.setSourceSubsampling(step, step, 0, 0);
                            return reader.read(0, param);
                        } finally {
                            reader.dispose();
                        }
                    }
                }
                if (!TaskRules.validEvidenceExtension(name) || !Desktop.isDesktopSupported()
                        || !Desktop.getDesktop().isSupported(Desktop.Action.OPEN)) {
                    throw new IOException("Hãy chọn Tải xuống để lưu tệp.");
                }
                Path tmp = Files.createTempFile("taskhub-", "." + ext);
                tmp.toFile().deleteOnExit();
                Files.write(tmp, bytes);
                Desktop.getDesktop().open(tmp.toFile());
                return null;
            }

            protected void done() {
                try {
                    BufferedImage image = get();
                    if (image != null) {
                        var pane = new JScrollPane(new JLabel(new ImageIcon(image)));
                        pane.setPreferredSize(new Dimension(Math.min(image.getWidth() + 8, 800), Math.min(image.getHeight() + 8, 550)));
                        JOptionPane.showMessageDialog(parent, pane, name, JOptionPane.PLAIN_MESSAGE);
                    } else if (destination != null) JOptionPane.showMessageDialog(parent, "Đã lưu tệp tại " + destination);
                } catch (ExecutionException ex) {
                    JOptionPane.showMessageDialog(parent, "Không thể mở hoặc lưu tệp. " + ex.getCause().getMessage());
                } catch (InterruptedException ex) {
                    Thread.currentThread().interrupt();
                }
            }
        }.execute();
    }
}
