package ui.auth;

import android.os.Bundle;
import android.widget.ImageView;

import androidx.appcompat.app.AppCompatActivity;

import com.example.naga.R;
import com.google.android.material.card.MaterialCardView;

public class SignupActivity extends AppCompatActivity {
    private MaterialCardView cardParent,cardTeacher;
    private String select = "";

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        // 회원가입 화면 연결
        setContentView(R.layout.signup_select);

        // 뒤로가기 아이콘 연결
        ImageView icBack = findViewById(R.id.ic_back);
        icBack.setOnClickListener(v -> {
            finish();
        });

        cardParent = findViewById(R.id.card_parent);
        cardTeacher = findViewById(R.id.card_teacher);
        resetCards();

        //학부모 선택
        cardParent.setOnClickListener(v->{
            select = "parent";
            cardParent.setStrokeColor(0xFFFFB21E);
            cardParent.setCardBackgroundColor(0xFFFDEFCB);
            setDefault(cardTeacher);
        });
        //교사 선택
        cardTeacher.setOnClickListener(v->{
            select = "teacher";
            cardTeacher.setStrokeColor(0xFF3BA55C);
            cardTeacher.setCardBackgroundColor(0xFFF7FFF4);
            setDefault(cardParent);
        });}

        //기본 상태
        private void resetCards() {
            setDefault(cardParent);
            setDefault(cardTeacher);
        }
        private void setDefault(MaterialCardView card){
            card.setStrokeColor(0xFFF0E3C0);
            card.setCardBackgroundColor(0xFFFFFFFF);
        }}