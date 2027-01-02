package android.util;
import java.io.*;
import java.nio.file.*;
public final class AtomicFile {
    private final File file;
    private final File staged;
    public AtomicFile(File file) { this.file = file; staged = new File(file + ".new"); }
    public FileOutputStream startWrite() throws IOException { return new FileOutputStream(staged); }
    public void finishWrite(FileOutputStream out) {
        try { out.close(); Files.move(staged.toPath(), file.toPath(), StandardCopyOption.REPLACE_EXISTING); }
        catch (IOException e) { throw new UncheckedIOException(e); }
    }
    public void failWrite(FileOutputStream out) { try { out.close(); } catch (IOException ignored) {} staged.delete(); }
    public void delete() { file.delete(); staged.delete(); }
    public byte[] readFully() throws IOException {
        try (FileInputStream in = new FileInputStream(file)) { return in.readAllBytes(); }
    }
}
