package entrega3;

import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.net.DatagramPacket;
import java.net.DatagramSocket;
import java.net.InetAddress;
import java.net.Socket;
import java.util.Scanner;

/**
 * Cliente híbrido UDP + TCP con comandos ampliados para examen PSP.
 */
public class ClienteHibrido {

    private static final String HOST_SERVIDOR = "localhost";
    private static final int PUERTO_UDP = 5000;
    private static final int PUERTO_TCP = 6000;

    public static void main(String[] args) throws Exception {
        Scanner teclado = new Scanner(System.in);
        DatagramSocket socketUDP = new DatagramSocket();

        System.out.print("Nombre: ");
        String usuario = teclado.nextLine().trim();
        enviarUDP("@hola#" + usuario, socketUDP);

        // Antes existía esto (se deja comentado para trazabilidad):
        // Thread hiloUDP = new Thread(() -> escucharUDP(socketUDP), "udp-receiver");

        Thread hiloUDP = new Thread(() -> escucharUDPyResponderAck(socketUDP), "udp-receiver");
        hiloUDP.start();

        while (true) {
            String entrada = teclado.nextLine().trim();

            if (entrada.startsWith("SUBIR ")) {
                subirFichero(entrada.split(" ", 2)[1]);
            } else if (entrada.startsWith("BAJAR ")) {
                bajarFichero(entrada.split(" ", 2)[1]);
            } else if (entrada.equals("LISTAR")) {
                listarFicheros();
            } else if (entrada.startsWith("BORRAR ")) {
                borrarFichero(entrada.split(" ", 2)[1]);
            } else if (entrada.startsWith("EXISTE ")) {
                existeFichero(entrada.split(" ", 2)[1]);
            } else if (entrada.startsWith("RENOMBRAR ")) {
                renombrarFichero(entrada);
            } else if (entrada.startsWith("cd ")) {
                cmdSimpleTCP(entrada);
            } else if (entrada.startsWith("md ")) {
                cmdSimpleTCP(entrada);
            } else if (entrada.startsWith("MGET ")) {
                mgetFicheros(entrada);
            } else if (entrada.startsWith("KICK ")) {
                cmdSimpleTCP(entrada);
            } else {
                enviarUDP(entrada, socketUDP);
            }

            if (entrada.equalsIgnoreCase("SALIR") || entrada.equals(".")) {
                socketUDP.close();
                break;
            }
        }
    }

    /**
     * Receptor UDP con soporte de ACK para broadcast fiable.
     */
    private static void escucharUDPyResponderAck(DatagramSocket socketUDP) {
        try {
            byte[] buffer = new byte[4096];
            while (true) {
                DatagramPacket packet = new DatagramPacket(buffer, buffer.length);
                socketUDP.receive(packet);
                String texto = new String(packet.getData(), 0, packet.getLength());

                // Si viene con etiqueta de broadcast, extraemos ID y respondemos ACK.
                if (texto.startsWith("[BCAST-ID:")) {
                    int finId = texto.indexOf("]");
                    if (finId > 10) {
                        String id = texto.substring(10, finId);
                        String limpio = texto.substring(finId + 1).trim();
                        System.out.println(limpio);

                        byte[] ackBytes = ("ACK#" + id).getBytes();
                        DatagramPacket ack = new DatagramPacket(
                                ackBytes,
                                ackBytes.length,
                                packet.getAddress(),
                                packet.getPort()
                        );
                        socketUDP.send(ack);
                        continue;
                    }
                }

                System.out.println(texto);
            }
        } catch (Exception ignored) {
            // Si el usuario cierra cliente abruptamente, no se envía SALIR.
            // El servidor mantendrá usuario hasta que lo expulsen o se gestione por control adicional.
        }
    }

    private static void enviarUDP(String mensaje, DatagramSocket socketUDP) throws IOException {
        byte[] datos = mensaje.getBytes();
        DatagramPacket packet = new DatagramPacket(
                datos,
                datos.length,
                InetAddress.getByName(HOST_SERVIDOR),
                PUERTO_UDP
        );
        socketUDP.send(packet);
    }

    private static void subirFichero(String rutaArchivo) throws IOException {
        File archivo = new File(rutaArchivo);
        if (!archivo.exists() || !archivo.isFile()) {
            System.out.println("ERR: el fichero no existe");
            return;
        }

        try (Socket socket = new Socket(HOST_SERVIDOR, PUERTO_TCP);
             DataInputStream dis = new DataInputStream(socket.getInputStream());
             DataOutputStream dos = new DataOutputStream(socket.getOutputStream());
             FileInputStream fis = new FileInputStream(archivo)) {

            dos.writeUTF("SUBIR " + archivo.getName());
            String respuesta = dis.readUTF();
            if (!"OK".equals(respuesta)) {
                System.out.println(respuesta);
                return;
            }

            byte[] contenido = fis.readAllBytes();
            dos.writeInt(contenido.length);
            dos.write(contenido);

            System.out.println(dis.readUTF());
        }
    }

    private static void bajarFichero(String nombreArchivo) throws IOException {
        if (nombreArchivo == null || nombreArchivo.isBlank()) {
            System.out.println("ERR: indica qué fichero bajar");
            return;
        }

        try (Socket socket = new Socket(HOST_SERVIDOR, PUERTO_TCP);
             DataInputStream dis = new DataInputStream(socket.getInputStream());
             DataOutputStream dos = new DataOutputStream(socket.getOutputStream())) {

            dos.writeUTF("BAJAR " + nombreArchivo);
            String cabecera = dis.readUTF();

            if (!cabecera.startsWith("OK")) {
                System.out.println(cabecera);
                return;
            }

            int tam = dis.readInt();
            byte[] datos = new byte[tam];
            dis.readFully(datos);

            try (FileOutputStream fos = new FileOutputStream(nombreArchivo)) {
                fos.write(datos);
            }

            System.out.println("OK descargado: " + nombreArchivo + " (" + tam + " bytes)");
        }
    }

    private static void listarFicheros() throws IOException {
        cmdSimpleTCP("LISTAR");
    }

    private static void borrarFichero(String nombreArchivo) throws IOException {
        cmdSimpleTCP("BORRAR " + nombreArchivo);
    }

    private static void existeFichero(String nombreArchivo) throws IOException {
        cmdSimpleTCP("EXISTE " + nombreArchivo);
    }

    private static void renombrarFichero(String comandoCompleto) throws IOException {
        cmdSimpleTCP(comandoCompleto);
    }

    private static void mgetFicheros(String comandoCompleto) throws IOException {
        try (Socket socket = new Socket(HOST_SERVIDOR, PUERTO_TCP);
             DataInputStream dis = new DataInputStream(socket.getInputStream());
             DataOutputStream dos = new DataOutputStream(socket.getOutputStream())) {

            dos.writeUTF(comandoCompleto);

            int total = dis.readInt();
            for (int i = 0; i < total; i++) {
                String nombre = dis.readUTF();
                boolean existe = dis.readBoolean();
                if (!existe) {
                    System.out.println("NO: " + nombre);
                    continue;
                }

                int tam = dis.readInt();
                byte[] datos = new byte[tam];
                dis.readFully(datos);

                try (FileOutputStream fos = new FileOutputStream(nombre)) {
                    fos.write(datos);
                }
                System.out.println("OK MGET: " + nombre + " (" + tam + " bytes)");
            }
        }
    }

    private static void cmdSimpleTCP(String comando) throws IOException {
        try (Socket socket = new Socket(HOST_SERVIDOR, PUERTO_TCP);
             DataInputStream dis = new DataInputStream(socket.getInputStream());
             DataOutputStream dos = new DataOutputStream(socket.getOutputStream())) {

            dos.writeUTF(comando);
            System.out.println(dis.readUTF());
        }
    }
}
