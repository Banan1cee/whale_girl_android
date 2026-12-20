package cn.whalegirl.mobile;

import android.accessibilityservice.AccessibilityService;
import android.app.KeyguardManager;
import android.graphics.Bitmap;
import android.hardware.HardwareBuffer;
import android.os.PowerManager;
import android.view.Display;
import android.view.accessibility.*;
import java.util.concurrent.*;
import java.util.function.*;

/** 两条流程共用同一个工作队列，调用方必须先核对目标窗口。 */
final class ScreenCapture {
    private static final ExecutorService CPU=Executors.newSingleThreadExecutor();
    static boolean focused(ChatSender service,int id) {
        try {
            if (!service.getSystemService(PowerManager.class).isInteractive() ||
                    service.getSystemService(KeyguardManager.class).isKeyguardLocked()) return false;
            AccessibilityNodeInfo root=service.getRootInActiveWindow();
            if (root==null || root.getWindowId()!=id ||
                    !Policy.WECHAT.equals(String.valueOf(root.getPackageName()))) return false;
            for (AccessibilityWindowInfo w:service.getWindows()) {
                if (w.getId()==id && w.isActive() && w.isFocused() &&
                        w.getType()==AccessibilityWindowInfo.TYPE_APPLICATION) return true;
            }
        } catch (RuntimeException ignored) {}
        return false;
    }
    interface Scan<T> { T read(Bitmap image) throws Exception; }
    static <T> void once(ChatSender service,BooleanSupplier valid,Scan<T> scan,Consumer<T> accept,IntConsumer fail) {
        if (!valid.getAsBoolean()) {fail.accept(-1);return;}
        try {
            service.takeScreenshot(Display.DEFAULT_DISPLAY,service.getMainExecutor(),new AccessibilityService.TakeScreenshotCallback() {
                @Override public void onFailure(int reason) {fail.accept(reason);}
                @Override public void onSuccess(AccessibilityService.ScreenshotResult result) {
                    try (HardwareBuffer buffer=result.getHardwareBuffer()) {
                        if (!valid.getAsBoolean()) {fail.accept(-1);return;}
                        Bitmap hardware=Bitmap.wrapHardwareBuffer(buffer,result.getColorSpace());
                        if (hardware==null) {fail.accept(-2);return;}
                        Bitmap image;
                        try {image=hardware.copy(Bitmap.Config.ARGB_8888,true);}
                        finally {hardware.recycle();}
                        if (image==null) {fail.accept(-2);return;}
                        CPU.execute(() -> {
                            try {
                                T value=scan.read(image);
                                service.getMainExecutor().execute(() -> {
                                    if (valid.getAsBoolean()) accept.accept(value); else fail.accept(-1);
                                });
                            } catch (Exception | LinkageError e) {
                                service.getMainExecutor().execute(() -> fail.accept(-3));
                            } finally {image.eraseColor(0);image.recycle();}
                        });
                    } catch (RuntimeException e) {fail.accept(-2);}
                }
            });
        } catch (RuntimeException e) {fail.accept(-2);}
    }
}
