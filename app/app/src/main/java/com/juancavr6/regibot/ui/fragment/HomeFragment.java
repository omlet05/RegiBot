package com.juancavr6.regibot.ui.fragment;

import static com.juancavr6.regibot.PermissionActivity.isAccessibilityServiceEnabled;


import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.ServiceConnection;
import android.graphics.Color;
import android.net.Uri;
import android.os.Bundle;

import androidx.activity.result.ActivityResult;
import androidx.activity.result.ActivityResultCallback;
import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.appcompat.widget.SwitchCompat;
import androidx.cardview.widget.CardView;
import androidx.fragment.app.Fragment;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import android.os.IBinder;
import android.provider.Settings;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.AdapterView;
import android.widget.ArrayAdapter;
import android.widget.ImageView;
import android.widget.Spinner;
import android.widget.TextView;
import android.widget.Toast;

import com.google.android.material.card.MaterialCardView;
import com.juancavr6.regibot.R;
import com.juancavr6.regibot.controller.EncounterPolicy;
import com.juancavr6.regibot.controller.SettingsController;
import com.juancavr6.regibot.controller.TeamRocketPolicy;
import com.juancavr6.regibot.services.ActionService;
import com.juancavr6.regibot.services.FloatingMenuService;
import com.juancavr6.regibot.ui.adapter.RecyclerAdapterMenuPriority;
import com.juancavr6.regibot.ui.decorator.ListSeparatorDecoration;
import com.juancavr6.regibot.utils.DialogHelper;


public class HomeFragment extends Fragment implements FloatingMenuService.Callbacks {


    private Context context;
    private Intent floatMenuServiceIntent;
    private Intent actionServiceIntent;
    private FloatingMenuService fmService;
    private Boolean isRunning = false;
    private boolean isServiceBound = false;
    private SettingsController controller;


    //UI
    private CardView mainButton;
    private ImageView mainButtonIcon;
    private TextView mainButtonText;
    private RecyclerView recycler_priority;
    private RecyclerView.LayoutManager layoutManager_recycler;
    private RecyclerAdapterMenuPriority adapter_priority;
    private SwitchCompat switch_fastCatch,switch_fixed, switch_throwBoost, switch_curveball, switch_saveCoords, switch_gifts, switch_giftOpen, switch_giftSend, switch_giftPin, switch_friendshipGuard, switch_rocketBattle, switch_autoIncubate;
    private Spinner spinner_shieldPolicy, spinner_ballType, spinner_berryType;
    private MaterialCardView kofiImage;

    @Override
    public View onCreateView(LayoutInflater inflater, ViewGroup container,
                             Bundle savedInstanceState) {
        View root = inflater.inflate(R.layout.fragment_home, container, false);
        //Init context and controller
        context = getContext();
        controller = SettingsController.getInstance(context);

        //Init Intents for services
        floatMenuServiceIntent = new Intent(context, FloatingMenuService.class);
        actionServiceIntent = new Intent(context, ActionService.class);

        //UI loaders
        initViews(root);
        setListeners(root);
        loadViews();

        return root;
    }

    //Launcher for open Overlay Permissions Screen
    public ActivityResultLauncher<Intent> startActivityIntent = registerForActivityResult(
            new ActivityResultContracts.StartActivityForResult(),
            new ActivityResultCallback<ActivityResult>() {
                @Override
                public void onActivityResult(ActivityResult result) {
                }
            });

    //Service Connection for FloatMenuService callbacks
    private final ServiceConnection mConnection = new ServiceConnection() {

        @Override
        public void onServiceConnected(ComponentName className, IBinder service) {
            Toast.makeText(context, getString(R.string.displayText_loading)+"...", Toast.LENGTH_SHORT).show();
            // We've binded to LocalService, cast the IBinder and get LocalService instance
            FloatingMenuService.LocalBinder binder = (FloatingMenuService.LocalBinder) service;
            fmService = binder.getServiceInstance(); //Get instance
            fmService.registerClient(HomeFragment.this); //Activity register in the service as client for callabcks!
        }


        @Override
        public void onServiceDisconnected(ComponentName arg0) {
            //Toast.makeText(context, "onServiceDisconnected called", Toast.LENGTH_SHORT).show();
        }
    };


    // Check if the permissions are granted
    private boolean checkPermissions(){

        if (!Settings.canDrawOverlays(context)) {
            DialogHelper.overlayPermissions(context,startActivityIntent);
        }else if(!isAccessibilityServiceEnabled(context, ActionService.class)){
            DialogHelper.accesibilityPermissions(context);
        }else return true;

        return false;
    }


    // Update the client with the service state
    @Override
    public void updateClient(boolean data) {
        isRunning = data;
        if(isRunning){// Service ready to play
            mainButton.setClickable(true);
        }
        else{ // Stopping the service
            if (isServiceBound) {
                isServiceBound = false;
                try {
                    context.unbindService(mConnection);
                } catch (IllegalArgumentException ignored) {}
            }
            context.stopService(floatMenuServiceIntent);
            mainButton.setClickable(true);
            updateMainButton();
        }


    }


    // --- UI
    public void initViews(View root) {
        mainButtonIcon = root.findViewById(R.id.mainButtonIcon);
        mainButtonText = root.findViewById(R.id.mainButtonText);
        kofiImage = root.findViewById(R.id.imageKofi);
        mainButton = root.findViewById(R.id.mainButton);
        recycler_priority = root.findViewById(R.id.recyclerPriority);
        layoutManager_recycler = new LinearLayoutManager(context);
        switch_fastCatch = root.findViewById(R.id.switch1);
        switch_throwBoost = root.findViewById(R.id.switch2);
        switch_curveball = root.findViewById(R.id.switchCurveball);
        switch_fixed = root.findViewById(R.id.switch3);
        switch_saveCoords = root.findViewById(R.id.switch4);
        switch_gifts = root.findViewById(R.id.switch5);
        switch_giftOpen = root.findViewById(R.id.switchGiftOpen);
        switch_giftSend = root.findViewById(R.id.switchGiftSend);
        switch_giftPin = root.findViewById(R.id.switchGiftPin);
        switch_friendshipGuard = root.findViewById(R.id.switch6);
        switch_rocketBattle = root.findViewById(R.id.switch7);
        switch_autoIncubate = root.findViewById(R.id.switchAutoIncubate);
        spinner_shieldPolicy = root.findViewById(R.id.spinner8);
        spinner_ballType = root.findViewById(R.id.spinnerBallType);
        spinner_berryType = root.findViewById(R.id.spinnerBerryType);


        if(controller.shouldFastCatch())
            switch_fastCatch.setChecked(true);
        if (controller.shouldThrowBoost())
            switch_throwBoost.setChecked(true);
        if (controller.shouldCurveballThrow())
            switch_curveball.setChecked(true);
        if(controller.shouldFixedPokeball()){
            switch_fixed.setChecked(true);
            switch_saveCoords.setEnabled(false);
        }else if(controller.shouldSaveCoords())
            switch_saveCoords.setChecked(true);
        boolean giftsOn = controller.shouldGiftsEnabled();
        switch_gifts.setChecked(giftsOn);
        switch_giftOpen.setChecked(controller.shouldGiftOpen());
        switch_giftSend.setChecked(controller.shouldGiftSend());
        switch_giftPin.setChecked(controller.shouldGiftPinPostcard());
        switch_giftOpen.setEnabled(giftsOn);
        switch_giftSend.setEnabled(giftsOn);
        switch_giftPin.setEnabled(giftsOn);
        switch_friendshipGuard.setEnabled(giftsOn);
        if(controller.shouldFriendshipGuard())
            switch_friendshipGuard.setChecked(true);
        if(controller.shouldRocketBattleEnabled())
            switch_rocketBattle.setChecked(true);
        if(controller.shouldAutoIncubateEggs())
            switch_autoIncubate.setChecked(true);

        String[] shieldLabels = new String[]{
                getString(R.string.shield_policy_always),
                getString(R.string.shield_policy_leaders_only),
                getString(R.string.shield_policy_never)
        };
        ArrayAdapter<String> shieldAdapter = new ArrayAdapter<>(context, android.R.layout.simple_spinner_item, shieldLabels);
        shieldAdapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
        spinner_shieldPolicy.setAdapter(shieldAdapter);
        spinner_shieldPolicy.setSelection(controller.getShieldPolicy().ordinal(), false);
        spinner_shieldPolicy.setEnabled(controller.shouldRocketBattleEnabled());

        String[] ballLabels = new String[]{
                getString(R.string.ball_type_default),
                getString(R.string.ball_type_poke),
                getString(R.string.ball_type_great),
                getString(R.string.ball_type_ultra)
        };
        ArrayAdapter<String> ballAdapter = new ArrayAdapter<>(context, android.R.layout.simple_spinner_item, ballLabels);
        ballAdapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
        spinner_ballType.setAdapter(ballAdapter);
        spinner_ballType.setSelection(controller.getBallType().ordinal(), false);

        String[] berryLabels = new String[]{
                getString(R.string.berry_type_none),
                getString(R.string.berry_type_razz),
                getString(R.string.berry_type_pinap),
                getString(R.string.berry_type_nanab),
                getString(R.string.berry_type_golden_razz),
                getString(R.string.berry_type_silver_pinap)
        };
        ArrayAdapter<String> berryAdapter = new ArrayAdapter<>(context, android.R.layout.simple_spinner_item, berryLabels);
        berryAdapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
        spinner_berryType.setAdapter(berryAdapter);
        spinner_berryType.setSelection(controller.getBerryType().ordinal(), false);






    }
    public void setListeners(View root) {
        kofiImage.setOnClickListener(v -> {
            Intent intent = new Intent(Intent.ACTION_VIEW);
            intent.setData(Uri.parse("https://ko-fi.com/omlet05"));
            startActivity(intent);
        });
        mainButton.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if(checkPermissions()){
                    if(isRunning){
                        updateClient(false);
                    }
                    else{
                        if (ActionService.instance == null) {
                            Toast.makeText(context, "Accessibility Service not running", Toast.LENGTH_SHORT).show();
                            return;
                        }
                        isServiceBound = context.bindService(floatMenuServiceIntent,mConnection,Context.BIND_AUTO_CREATE);
                        context.startService(floatMenuServiceIntent);
                        ActionService.instance.handleAction("play");

                        launchPokemonGoApp();
                        isRunning = true;
                        mainButton.setClickable(false);
                        updateMainButton();
                    }

                }
            }
        });
        recycler_priority.setLayoutManager(layoutManager_recycler);
        recycler_priority.addItemDecoration(new ListSeparatorDecoration(context));
        switch_fastCatch.setOnCheckedChangeListener((buttonView, isChecked) -> {
            controller.setFastCatch(isChecked);
        });
        switch_throwBoost.setOnCheckedChangeListener((buttonView, isChecked) -> {
            controller.setThrowBoost(isChecked);
        });
        switch_curveball.setOnCheckedChangeListener((buttonView, isChecked) -> {
            controller.setCurveballThrow(isChecked);
        });
        switch_fixed.setOnCheckedChangeListener((buttonView, isChecked) -> {
            if (isChecked) {
                controller.setFixedPokeball(true);
                controller.setSaveCoords(false);
                switch_saveCoords.setChecked(false);
                switch_saveCoords.setEnabled(false);
            } else {
                controller.setFixedPokeball(false);
                switch_saveCoords.setEnabled(true);
            }
        });
        switch_saveCoords.setOnCheckedChangeListener((buttonView, isChecked) -> {
            controller.setSaveCoords(isChecked);
        });
        switch_gifts.setOnCheckedChangeListener((buttonView, isChecked) -> {
            controller.setGiftsEnabled(isChecked);
            switch_giftOpen.setEnabled(isChecked);
            switch_giftSend.setEnabled(isChecked);
            switch_giftPin.setEnabled(isChecked);
            switch_friendshipGuard.setEnabled(isChecked);
        });
        switch_giftOpen.setOnCheckedChangeListener((buttonView, isChecked) -> {
            controller.setGiftOpen(isChecked);
        });
        switch_giftSend.setOnCheckedChangeListener((buttonView, isChecked) -> {
            controller.setGiftSend(isChecked);
        });
        switch_giftPin.setOnCheckedChangeListener((buttonView, isChecked) -> {
            controller.setGiftPinPostcard(isChecked);
        });
        switch_friendshipGuard.setOnCheckedChangeListener((buttonView, isChecked) -> {
            controller.setFriendshipGuard(isChecked);
        });
        switch_rocketBattle.setOnCheckedChangeListener((buttonView, isChecked) -> {
            controller.setRocketBattleEnabled(isChecked);
            spinner_shieldPolicy.setEnabled(isChecked);
        });
        switch_autoIncubate.setOnCheckedChangeListener((buttonView, isChecked) -> {
            controller.setAutoIncubateEggs(isChecked);
        });
        spinner_shieldPolicy.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener() {
            @Override
            public void onItemSelected(AdapterView<?> parent, View view, int position, long id) {
                TeamRocketPolicy.ShieldPolicy[] policies = TeamRocketPolicy.ShieldPolicy.values();
                if (position >= 0 && position < policies.length && policies[position] != controller.getShieldPolicy()) {
                    controller.setShieldPolicy(policies[position]);
                }
            }

            @Override
            public void onNothingSelected(AdapterView<?> parent) {}
        });
        spinner_ballType.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener() {
            @Override
            public void onItemSelected(AdapterView<?> parent, View view, int position, long id) {
                EncounterPolicy.BallType[] vals = EncounterPolicy.BallType.values();
                if (position >= 0 && position < vals.length && vals[position] != controller.getBallType()) {
                    controller.setBallType(vals[position]);
                }
            }

            @Override
            public void onNothingSelected(AdapterView<?> parent) {}
        });
        spinner_berryType.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener() {
            @Override
            public void onItemSelected(AdapterView<?> parent, View view, int position, long id) {
                EncounterPolicy.BerryType[] vals = EncounterPolicy.BerryType.values();
                if (position >= 0 && position < vals.length && vals[position] != controller.getBerryType()) {
                    controller.setBerryType(vals[position]);
                }
            }

            @Override
            public void onNothingSelected(AdapterView<?> parent) {}
        });
    }


    private void loadViews() {

        adapter_priority = new RecyclerAdapterMenuPriority(context);

        recycler_priority.setAdapter(adapter_priority);
        recycler_priority.setHasFixedSize(true);
    }

    private void  updateMainButton(){


        if (isRunning){
            mainButton.setCardBackgroundColor(Color.parseColor("#C4C4C4"));
            mainButtonIcon.setImageResource(android.R.drawable.ic_media_pause);
            mainButtonText.setText("STOP");
        }
        else{
            mainButton.setCardBackgroundColor(Color.parseColor("#673AB7"));
            mainButtonIcon.setImageResource(android.R.drawable.ic_media_play);
            mainButtonText.setText("START");

        }


    }
  // Launch the Pokemon Go app
    private void launchPokemonGoApp() {
        try{
            Intent launchIntent = context.getPackageManager().getLaunchIntentForPackage("com.nianticlabs.pokemongo");
            startActivity( launchIntent );
        }
        catch (Exception e){
            Toast.makeText(context, "Failed to start Pokemon Go", Toast.LENGTH_SHORT).show();
        }
    }
}