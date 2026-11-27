package com.example.cesbavoicecontrol;
import android.Manifest;
import android.app.Activity;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.os.Bundle;
import android.speech.RecognitionListener;
import android.speech.RecognizerIntent;
import android.speech.SpeechRecognizer;
import android.speech.tts.TextToSpeech;
import android.view.View;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;
import android.hardware.camera2.CameraManager;
import android.provider.Settings;
import java.text.Normalizer;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.Locale;

public class MainActivity extends Activity {

    private static final int PERMISO_MICROFONO = 101;

    private static final int PERMISO_CAMARA = 102;

    private CameraManager administradorCamara;
    private String idCamara;
    private boolean linternaEncendida = false;

    private final Locale idioma = new Locale("es", "MX");

    private SpeechRecognizer reconocedor;
    private TextToSpeech voz;

    private boolean escuchando = false;
    private boolean vozLista = false;
    private boolean destruida = false;

    private TextView txtEstado;
    private TextView txtReconocido;
    private TextView txtRespuesta;

    private Button btnEscuchar;
    private Button btnCancelar;

    private LinearLayout mainPanel;
    private LinearLayout panelCalculadora;

    private EditText numA;
    private EditText numB;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_main);
        administradorCamara = (CameraManager)
                getSystemService(CAMERA_SERVICE);

        try {
            String[] camaras = administradorCamara.getCameraIdList();

            for (String id : camaras) {
                if (administradorCamara.getCameraCharacteristics(id)
                        .get(android.hardware.camera2.CameraCharacteristics.FLASH_INFO_AVAILABLE)
                        != null
                        && Boolean.TRUE.equals(
                        administradorCamara.getCameraCharacteristics(id)
                                .get(android.hardware.camera2.CameraCharacteristics.FLASH_INFO_AVAILABLE))) {

                    idCamara = id;
                    break;
                }
            }
        } catch (Exception e) {
            idCamara = null;
        }

        txtEstado = findViewById(R.id.txtEstado);
        txtReconocido = findViewById(R.id.txtReconocido);
        txtRespuesta = findViewById(R.id.txtRespuesta);

        btnEscuchar = findViewById(R.id.btnEscuchar);
        btnCancelar = findViewById(R.id.btnCancelar);

        mainPanel = findViewById(R.id.mainPanel);
        panelCalculadora = findViewById(R.id.panelCalculadora);

        numA = findViewById(R.id.numA);
        numB = findViewById(R.id.numB);

        Button btnSumar = findViewById(R.id.btnSumar);
        Button btnCerrarCalc = findViewById(R.id.btnCerrarCalc);

        btnEscuchar.setOnClickListener(v -> solicitarOEscuchar());

        btnCancelar.setOnClickListener(v -> cancelarEscucha());

        btnSumar.setOnClickListener(v -> sumar());

        btnCerrarCalc.setOnClickListener(v -> {
            panelCalculadora.setVisibility(View.GONE);
            responder("Calculadora cerrada");
        });

        btnCancelar.setEnabled(false);

        prepararVoz();
        prepararReconocimiento();
    }

    // Inicializar texto a voz
    private void prepararVoz() {
        voz = new TextToSpeech(this, estado -> {
            if (destruida || voz == null) {
                return;
            }

            if (estado == TextToSpeech.SUCCESS) {
                int resultado = voz.setLanguage(idioma);

                vozLista =
                        resultado != TextToSpeech.LANG_MISSING_DATA
                                && resultado != TextToSpeech.LANG_NOT_SUPPORTED;

                if (!vozLista) {
                    txtEstado.setText("Idioma de voz no disponible");
                }
            } else {
                vozLista = false;
                txtEstado.setText("Servicio de voz no disponible");
            }
        });
    }

    // Preparar reconocimiento de voz
    private void prepararReconocimiento() {
        if (!SpeechRecognizer.isRecognitionAvailable(this)) {
            txtEstado.setText("Reconocimiento de voz no disponible");
            btnEscuchar.setEnabled(false);
            return;
        }

        reconocedor = SpeechRecognizer.createSpeechRecognizer(this);

        reconocedor.setRecognitionListener(new RecognitionListener() {

            @Override
            public void onReadyForSpeech(Bundle params) {
                txtEstado.setText("Escuchando...");
            }

            @Override
            public void onBeginningOfSpeech() {
                txtEstado.setText("Voz detectada");
            }

            @Override
            public void onRmsChanged(float rmsdB) {
            }

            @Override
            public void onBufferReceived(byte[] buffer) {
            }

            @Override
            public void onEndOfSpeech() {
                txtEstado.setText("Procesando...");
            }

            @Override
            public void onError(int error) {
                finalizarEscucha();

                String mensaje;

                switch (error) {
                    case SpeechRecognizer.ERROR_NO_MATCH:
                        mensaje = "No reconocí las palabras";
                        break;

                    case SpeechRecognizer.ERROR_SPEECH_TIMEOUT:
                        mensaje = "No detecté tu voz";
                        break;

                    case SpeechRecognizer.ERROR_NETWORK:
                    case SpeechRecognizer.ERROR_NETWORK_TIMEOUT:
                        mensaje = "Error de conexión";
                        break;

                    case SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS:
                        mensaje = "No hay permiso para utilizar el micrófono";
                        break;

                    case SpeechRecognizer.ERROR_RECOGNIZER_BUSY:
                        mensaje = "El reconocedor está ocupado";
                        break;

                    default:
                        mensaje = "Error de reconocimiento: " + error;
                        break;
                }

                txtEstado.setText("Error");
                txtRespuesta.setText(mensaje);
            }

            @Override
            public void onResults(Bundle results) {
                finalizarEscucha();

                ArrayList<String> frases = results.getStringArrayList(
                        SpeechRecognizer.RESULTS_RECOGNITION);

                if (frases == null || frases.isEmpty()) {
                    responder("No se obtuvo una transcripción");
                    return;
                }

                String frase = frases.get(0);
                txtReconocido.setText(frase);

                procesarComando(frase);
            }

            @Override
            public void onPartialResults(Bundle results) {
            }

            @Override
            public void onEvent(int eventType, Bundle params) {
            }
        });

        txtEstado.setText("Listo para escuchar");
    }

    // Solicitar permiso del micrófono
    private void solicitarOEscuchar() {
        if (destruida || escuchando || reconocedor == null) {
            return;
        }

        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO)
                != PackageManager.PERMISSION_GRANTED) {

            requestPermissions(
                    new String[]{Manifest.permission.RECORD_AUDIO},
                    PERMISO_MICROFONO
            );

            return;
        }

        iniciarEscucha();
    }


    @Override
    public void onRequestPermissionsResult(
            int requestCode,
            String[] permissions,
            int[] grantResults) {

        super.onRequestPermissionsResult(
                requestCode, permissions, grantResults);

        if (requestCode == PERMISO_MICROFONO) {

            if (grantResults.length > 0
                    && grantResults[0] == PackageManager.PERMISSION_GRANTED) {
                iniciarEscucha();
            } else {
                responder("Debes autorizar el micrófono");
            }

        } else if (requestCode == PERMISO_CAMARA) {

            if (grantResults.length > 0
                    && grantResults[0] == PackageManager.PERMISSION_GRANTED) {
                cambiarLinterna(true);
            } else {
                responder("Debes autorizar la cámara para usar la linterna");
            }
        }
    }


    // Iniciar reconocimiento
    private void iniciarEscucha() {
        if (destruida || escuchando || reconocedor == null) {
            return;
        }

        if (voz != null) {
            voz.stop();
        }

        Intent intent = new Intent(
                RecognizerIntent.ACTION_RECOGNIZE_SPEECH);

        intent.putExtra(
                RecognizerIntent.EXTRA_LANGUAGE_MODEL,
                RecognizerIntent.LANGUAGE_MODEL_FREE_FORM);

        intent.putExtra(
                RecognizerIntent.EXTRA_LANGUAGE,
                "es-MX");

        intent.putExtra(
                RecognizerIntent.EXTRA_MAX_RESULTS,
                3);

        escuchando = true;
        btnEscuchar.setEnabled(false);
        btnCancelar.setEnabled(true);
        txtEstado.setText("Preparando micrófono...");

        try {
            reconocedor.startListening(intent);
        } catch (Exception e) {
            finalizarEscucha();
            txtEstado.setText("No se pudo iniciar el reconocimiento");
            txtRespuesta.setText(
                    e.getMessage() != null ? e.getMessage() : "Error desconocido");
        }
    }

    // Cancelar reconocimiento
    private void cancelarEscucha() {
        if (!escuchando || reconocedor == null) {
            return;
        }

        reconocedor.cancel();
        finalizarEscucha();
        txtEstado.setText("Escucha cancelada");
    }

    private void finalizarEscucha() {
        escuchando = false;

        if (btnEscuchar != null) {
            btnEscuchar.setEnabled(reconocedor != null && !destruida);
        }

        if (btnCancelar != null) {
            btnCancelar.setEnabled(false);
        }
    }

    // Normalizar texto para comparar comandos
    private String normalizar(String texto) {
        String resultado = Normalizer.normalize(
                texto.toLowerCase(idioma),
                Normalizer.Form.NFD);

        resultado = resultado.replaceAll("\\p{M}+", "");
        resultado = resultado.replaceAll("[^a-z0-9 ]", " ");

        return resultado.replaceAll("\\s+", " ").trim();
    }

    // Interpretar comandos
    private void procesarComando(String frase) {
        String comando = normalizar(frase);

        if (comando.matches(".\\b(no|nunca|evita|sin)\\b.")) {
            responder("Detecté una negación. No ejecutaré la acción.");
            return;
        }

        if (comando.equals("hola cesba") || comando.equals("hola")) {
            responder("Hola. Bienvenido a CESBA Voice Control.");

        } else if (comando.contains("que hora es")
                || comando.equals("hora")) {

            String hora = new SimpleDateFormat("HH:mm", idioma)
                    .format(new Date());

            responder("Son las " + hora);

        } else if (comando.contains("que fecha es")
                || comando.contains("fecha de hoy")) {

            String fecha = new SimpleDateFormat(
                    "EEEE d 'de' MMMM 'de' yyyy", idioma)
                    .format(new Date());

            responder("Hoy es " + fecha);

        } else if (comando.equals("cambiar a azul")) {
            mainPanel.setBackgroundColor(Color.rgb(24, 42, 87));
            responder("Color azul aplicado");

        } else if (comando.equals("cambiar a rojo")) {
            mainPanel.setBackgroundColor(Color.rgb(126, 34, 52));
            responder("Color rojo aplicado");

        } else if (comando.equals("abrir calculadora")) {
            panelCalculadora.setVisibility(View.VISIBLE);
            responder("Calculadora abierta");

        } else if (comando.equals("leer mensaje")) {
            responder("La programación móvil permite crear aplicaciones Android.");

        } else if (comando.equals("prender linterna")
                || comando.equals("encender linterna")) {

            cambiarLinterna(true);

        } else if (comando.equals("apagar linterna")) {

            cambiarLinterna(false);

        } else if (comando.equals("abrir camara")) {

            abrirCamara();

        } else if (comando.equals("abrir youtube")) {

            abrirYouTube();

        } else if (comando.equals("abrir ajustes")) {

            abrirAjustes();

        } else if (comando.equals("ayuda")) {
            responder("Puedes decir: hola CESBA, qué hora es, "
                    + "qué fecha es hoy, cambiar a azul, cambiar a rojo, "
                    + "abrir calculadora, leer mensaje, prender linterna, "
                    + "apagar linterna, abrir cámara, abrir YouTube "
                    + "o abrir ajustes.");

        } else {
            responder("Comando desconocido. Di ayuda para conocer las instrucciones.");
        }
    }

    // Calculadora
    private void sumar() {
        try {
            String textoA = numA.getText().toString().trim();
            String textoB = numB.getText().toString().trim();

            if (textoA.isEmpty() || textoB.isEmpty()) {
                responder("Introduce los dos números");
                return;
            }

            double a = Double.parseDouble(textoA.replace(',', '.'));
            double b = Double.parseDouble(textoB.replace(',', '.'));

            double resultado = a + b;

            responder("El resultado es " + resultado);

        } catch (NumberFormatException e) {
            responder("Introduce dos números válidos");
        }
    }

    // Mostrar y pronunciar respuestas
    private void responder(String mensaje) {
        if (destruida) {
            return;
        }

        txtRespuesta.setText(mensaje);
        txtEstado.setText("Listo para escuchar");

        if (vozLista && voz != null) {
            voz.speak(
                    mensaje,
                    TextToSpeech.QUEUE_FLUSH,
                    null,
                    "cesba-" + System.currentTimeMillis());
        }
    }


    // Prender o apagar la linterna
    private void cambiarLinterna(boolean encender) {
        if (checkSelfPermission(Manifest.permission.CAMERA)
                != PackageManager.PERMISSION_GRANTED) {

            requestPermissions(
                    new String[]{Manifest.permission.CAMERA},
                    PERMISO_CAMARA
            );
            return;
        }

        if (administradorCamara == null || idCamara == null) {
            responder("Este dispositivo no tiene una linterna compatible");
            return;
        }

        try {
            administradorCamara.setTorchMode(idCamara, encender);
            linternaEncendida = encender;

            if (encender) {
                responder("Linterna encendida");
            } else {
                responder("Linterna apagada");
            }

        } catch (Exception e) {
            responder("No se pudo cambiar el estado de la linterna");
        }
    }

    // Abrir la cámara del celular
    private void abrirCamara() {
        Intent intent = new Intent(
                android.provider.MediaStore.ACTION_IMAGE_CAPTURE);

        if (intent.resolveActivity(getPackageManager()) != null) {
            startActivity(intent);
            responder("Abriendo cámara");
        } else {
            responder("No se encontró una aplicación de cámara");
        }
    }

    // Abrir YouTube
    private void abrirYouTube() {
        try {
            Intent intent = new Intent(
                    Intent.ACTION_VIEW,
                    android.net.Uri.parse("https://www.youtube.com"));

            startActivity(intent);
            responder("Abriendo YouTube");

        } catch (Exception e) {
            responder("No se pudo abrir YouTube");
        }
    }

    // Abrir ajustes del celular
    private void abrirAjustes() {
        try {
            Intent intent = new Intent(Settings.ACTION_SETTINGS);
            startActivity(intent);
            responder("Abriendo ajustes del celular");

        } catch (Exception e) {
            responder("No se pudieron abrir los ajustes");
        }
    }


    // Liberar recursos
    @Override
    protected void onDestroy() {
        destruida = true;

        if (reconocedor != null) {
            reconocedor.cancel();
            reconocedor.destroy();
            reconocedor = null;
        }

        if (voz != null) {
            voz.stop();
            voz.shutdown();
            voz = null;
        }

        super.onDestroy();
    }
}