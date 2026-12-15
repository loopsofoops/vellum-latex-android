package android.print;

import android.os.CancellationSignal;
import android.os.Handler;
import android.os.Looper;
import android.os.ParcelFileDescriptor;
import java.io.File;
import java.io.FileInputStream;

public class PdfPrint {
    private final PrintAttributes printAttributes;

    public interface CallbackPrint {
        void onSuccess(File file);
        void onFailure(String reason);
    }

    public PdfPrint(PrintAttributes printAttributes) {
        this.printAttributes = printAttributes;
    }

    public void print(final PrintDocumentAdapter printAdapter, final File outputFile, final CallbackPrint callback) {
        Handler mainHandler = new Handler(Looper.getMainLooper());
        mainHandler.post(() -> {
            try {
                if (outputFile.getParentFile() != null && !outputFile.getParentFile().exists()) {
                    outputFile.getParentFile().mkdirs();
                }
                if (outputFile.exists()) {
                    outputFile.delete();
                }
                outputFile.createNewFile();

                final ParcelFileDescriptor pfd = ParcelFileDescriptor.open(
                        outputFile,
                        ParcelFileDescriptor.MODE_CREATE | ParcelFileDescriptor.MODE_READ_WRITE | ParcelFileDescriptor.MODE_TRUNCATE
                );

                printAdapter.onStart();
                printAdapter.onLayout(null, printAttributes, null, new PrintDocumentAdapter.LayoutResultCallback() {
                    @Override
                    public void onLayoutFinished(PrintDocumentInfo info, boolean changed) {
                        printAdapter.onWrite(
                                new PageRange[]{PageRange.ALL_PAGES},
                                pfd,
                                new CancellationSignal(),
                                new PrintDocumentAdapter.WriteResultCallback() {
                                    @Override
                                    public void onWriteFinished(PageRange[] pages) {
                                        try {
                                            pfd.close();
                                        } catch (Exception ignored) {
                                        }
                                        try {
                                            printAdapter.onFinish();
                                        } catch (Exception ignored) {
                                        }
                                        if (isValidPdf(outputFile)) {
                                            callback.onSuccess(outputFile);
                                        } else {
                                            callback.onFailure("Generated PDF payload was empty or invalid.");
                                        }
                                    }

                                    @Override
                                    public void onWriteFailed(CharSequence error) {
                                        closeQuietly(pfd);
                                        finishQuietly(printAdapter);
                                        callback.onFailure(error != null ? error.toString() : "PDF write failed.");
                                    }

                                    @Override
                                    public void onWriteCancelled() {
                                        closeQuietly(pfd);
                                        finishQuietly(printAdapter);
                                        callback.onFailure("PDF export cancelled.");
                                    }
                                }
                        );
                    }

                    @Override
                    public void onLayoutFailed(CharSequence error) {
                        closeQuietly(pfd);
                        finishQuietly(printAdapter);
                        callback.onFailure(error != null ? error.toString() : "PDF layout failed.");
                    }

                    @Override
                    public void onLayoutCancelled() {
                        closeQuietly(pfd);
                        finishQuietly(printAdapter);
                        callback.onFailure("PDF layout cancelled.");
                    }
                }, null);
            } catch (Exception e) {
                callback.onFailure(e.getMessage() != null ? e.getMessage() : "Unexpected PDF export error.");
            }
        });
    }

    private boolean isValidPdf(File file) {
        if (!file.exists() || file.length() < 32) return false;
        try (FileInputStream fis = new FileInputStream(file)) {
            byte[] header = new byte[4];
            if (fis.read(header) != 4) return false;
            return header[0] == '%' && header[1] == 'P' && header[2] == 'D' && header[3] == 'F';
        } catch (Exception e) {
            return false;
        }
    }

    private void closeQuietly(ParcelFileDescriptor pfd) {
        try {
            if (pfd != null) pfd.close();
        } catch (Exception ignored) {
        }
    }

    private void finishQuietly(PrintDocumentAdapter adapter) {
        try {
            adapter.onFinish();
        } catch (Exception ignored) {
        }
    }
}
