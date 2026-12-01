package com.example.naga.ui.teacher;

import android.app.AlertDialog;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.graphics.Color;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.TextView;
import android.widget.Toast;

import androidx.appcompat.app.AppCompatActivity;

import com.example.naga.R;
import com.example.naga.data.child.ChildRepository;
import com.example.naga.data.child.ChildPhotoRepository;
import com.example.naga.data.common.model.Child;
import com.example.naga.data.common.model.Kindergarten;
import com.example.naga.data.kindergarten.KindergartenRepository;
import com.example.naga.data.kindergarten.KindergartenManagementRepository;
import com.example.naga.data.kindergarten.TeacherEnrollmentRepository;

import com.google.android.gms.tasks.Task;
import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.firestore.DocumentSnapshot;
import com.google.firebase.firestore.FirebaseFirestore;
import com.google.firebase.firestore.QuerySnapshot;
import com.google.firebase.Timestamp;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Locale;
import java.util.concurrent.atomic.AtomicInteger;

public class JoinRequestActivity extends AppCompatActivity {

    private static final int TEACHER_APPROVED = 1;

    private static final String TYPE_PARENT = "PARENT";
    private static final String TYPE_TEACHER = "TEACHER";

    LinearLayout requestContainer;

    TextView tvEmpty;
    TextView tabPending;
    TextView tabCompleted;

    TextView tvCenterName;
    TextView tvInviteCode;
    TextView tvInviteExpiry;
    TextView btnCopy;
    TextView btnRegenerate;

    ArrayList<RequestItem> pendingRequests = new ArrayList<>();
    ArrayList<RequestItem> completedRequests = new ArrayList<>();

    boolean showPending = true;
    boolean isLoading = false;

    boolean isInviteLoading = false;
    boolean isRegeneratingInviteCode = false;

    String centerCode = "";
    String currentKgId = "";
    String classId = "";

    ChildRepository childRepository;
    private ChildPhotoRepository childPhotoRepository;

    KindergartenRepository kindergartenRepository;
    KindergartenManagementRepository kindergartenManagementRepository;
    TeacherEnrollmentRepository teacherEnrollmentRepository;

    FirebaseFirestore db;

    int loadingPartsRemaining = 0;

    static class RequestItem {

        String childId;
        String initial;
        String name;
        String role;
        String detail;
        String status;
        String type;

    }}
