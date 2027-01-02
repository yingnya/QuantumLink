package com.quantstrato.quantumlink;

import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Typeface;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.card.MaterialCardView;

/** Native Material presentation helpers, no app/session logic. */
final class DashboardUi {
    static final int INK=0xff3e2930, MUTED=0xff796568, ACCENT=0xff8c4d69;
    static final int SURFACE=0xfffffafb, ROSE=0xfff9eaf0, OUTLINE=0xffeadde1;
    private final Context context;
    DashboardUi(Context context){this.context=context;}
    int dp(int n){return Math.round(context.getResources().getDisplayMetrics().density*n);}
    LinearLayout column(){
        LinearLayout result=new LinearLayout(context);result.setOrientation(LinearLayout.VERTICAL);return result;
    }
    LinearLayout row(){
        LinearLayout result=new LinearLayout(context);result.setOrientation(LinearLayout.HORIZONTAL);result.setGravity(Gravity.CENTER_VERTICAL);return result;
    }
    LinearLayout card(LinearLayout parent,int background){
        MaterialCardView card=new MaterialCardView(context);card.setRadius(dp(22));card.setCardElevation(0);
        card.setStrokeWidth(dp(1));card.setStrokeColor(OUTLINE);card.setCardBackgroundColor(background);
        LinearLayout.LayoutParams outer=new LinearLayout.LayoutParams(-1,-2);outer.setMargins(0,dp(4),0,dp(10));
        parent.addView(card,outer);LinearLayout body=column();body.setPadding(dp(15),dp(12),dp(15),dp(12));card.addView(body);
        return body;
    }
    TextView text(String text,int size,boolean bold,int color){
        TextView t=new TextView(context);t.setText(text);t.setTextColor(color);t.setTextSize(size);
        t.setPadding(0,dp(3),0,dp(3));if(bold)t.setTypeface(Typeface.DEFAULT,Typeface.BOLD);return t;
    }
    MaterialButton action(String text,int icon,boolean primary,Runnable onClick){
        MaterialButton b=new MaterialButton(context);b.setText(text);b.setTextSize(13);
        b.setAllCaps(false);b.setMaxLines(2);b.setEllipsize(TextUtils.TruncateAt.END);
        b.setCornerRadius(dp(16));b.setMinHeight(dp(48));b.setMinimumHeight(dp(48));
        b.setPadding(dp(10),dp(7),dp(10),dp(7));b.setInsetTop(0);b.setInsetBottom(0);
        if(icon!=0){b.setIconResource(icon);b.setIconSize(dp(19));b.setIconPadding(dp(5));b.setIconGravity(MaterialButton.ICON_GRAVITY_TEXT_START);}
        int fg=primary?0xffffffff:ACCENT,bg=primary?ACCENT:0xfff7e8ee;
        b.setBackgroundTintList(new ColorStateList(new int[][]{new int[]{-android.R.attr.state_enabled},new int[]{}},new int[]{0xffeee8ea,bg}));
        ColorStateList colors=new ColorStateList(new int[][]{new int[]{-android.R.attr.state_enabled},new int[]{}},new int[]{0xffa1989b,fg});
        b.setTextColor(colors);b.setIconTint(colors);b.setStrokeWidth(0);b.setOnClickListener(v->onClick.run());return b;
    }
    MaterialButton compact(String text,int icon,Runnable action){return action(text,icon,false,action);}
    LinearLayout.LayoutParams cell(){
        LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(0,-2,1);p.setMargins(dp(3),dp(4),dp(3),dp(4));return p;
    }
    void pair(LinearLayout parent,View left,View right){
        LinearLayout line=row();parent.addView(line);line.addView(left,cell());line.addView(right,cell());
    }
    void selectSegment(MaterialButton b,boolean active){
        b.setBackgroundTintList(ColorStateList.valueOf(active?ACCENT:0xfff4e7ed));
        b.setTextColor(active?0xffffffff:ACCENT);b.setIconTint(ColorStateList.valueOf(active?0xffffffff:ACCENT));b.setSelected(active);
    }
}
