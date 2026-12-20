package cn.whalegirl.mobile;

import android.inputmethodservice.InputMethodService;
import android.text.InputType;
import android.view.*;
import android.view.inputmethod.*;
import android.widget.*;

/** 专用于测试机。不监听按键，不读取其他应用的输入，不使用剪贴板。 */
public final class WhaleKeyboard extends InputMethodService {
    private static WhaleKeyboard current;
    private static int generation;
    @Override public boolean onEvaluateFullscreenMode() { return false; }
    @Override public View onCreateInputView() {
        TextView bar=new TextView(this);
        bar.setText("鲸鲸测试输入法   ·   点此切换键盘");
        bar.setBackgroundColor(0xffeaf0ff); bar.setTextColor(0xff234eaa);
        bar.setTextSize(16); bar.setGravity(Gravity.CENTER);
        bar.setMinHeight(Math.round(getResources().getDisplayMetrics().density*64));
        bar.setOnClickListener(v -> getSystemService(InputMethodManager.class).showInputMethodPicker());
        return bar;
    }
    @Override public void onStartInput(EditorInfo info,boolean restarting) {
        super.onStartInput(info,restarting);
        generation++; current=allowed(info)?this:null;
    }
    @Override public void onFinishInput() { clear(); super.onFinishInput(); }
    @Override public void onDestroy() { clear(); super.onDestroy(); }
    private void clear() { if (current==this) { current=null; generation++; } }
    private static boolean allowed(EditorInfo info) {
        if (info==null || !Policy.WECHAT.equals(info.packageName) || (info.inputType&InputType.TYPE_MASK_CLASS)!=InputType.TYPE_CLASS_TEXT)
            return false;
        int kind=info.inputType&InputType.TYPE_MASK_VARIATION;
        return kind==InputType.TYPE_TEXT_VARIATION_NORMAL || kind==InputType.TYPE_TEXT_VARIATION_SHORT_MESSAGE ||
                kind==InputType.TYPE_TEXT_VARIATION_LONG_MESSAGE;
    }
    static int active() { return current!=null && current.isInputViewShown() && allowed(current.getCurrentInputEditorInfo())?generation:-1; }
    static boolean matches(int id,String expected) {
        if (id<0 || active()!=id) return false;
        InputConnection input=current.getCurrentInputConnection();
        if (input==null) return false;
        // 选择中的草稿不能被替换，检查光标两侧且不保存输入框内容。
        ExtractedTextRequest request=new ExtractedTextRequest();
        request.hintMaxChars=expected.length()+1; request.hintMaxLines=10;
        ExtractedText info=input.getExtractedText(request,0);
        if (info!=null && (info.selectionStart!=info.selectionEnd ||
                info.startOffset!=0 || info.text==null || !expected.contentEquals(info.text))) return false;
        CharSequence selection=input.getSelectedText(0);
        if (selection!=null && selection.length()!=0) return false;
        CharSequence before=input.getTextBeforeCursor(expected.length()+1,0);
        CharSequence after=input.getTextAfterCursor(1,0);
        return before!=null && after!=null && expected.contentEquals(before) && after.length()==0 && active()==id;
    }
    static boolean commit(int id,String text) {
        if (text.isEmpty() || !matches(id,"")) return false;
        InputConnection input=current.getCurrentInputConnection();
        return input!=null && input.commitText(text,1);
    }
}
