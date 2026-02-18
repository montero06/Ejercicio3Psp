/*
 * Click nbfs://nbhost/SystemFileSystem/Templates/Licenses/license-default.txt to change this license
 * Click nbfs://nbhost/SystemFileSystem/Templates/Classes/Class.java to edit this template
 */
package entrega3;

import java.io.*;
import java.net.*;
import java.util.Scanner;

/**
 *
 * @author Usuario
 */
public class ClienteHibrido {
    private static final String SERVIDOR = "localhost";
    private static final int PUERTO_UDP = 5000;
    private static final int PUERTO_TCP = 6000;

    public static void main(String[] args) throws Exception {

        Scanner teclado = new Scanner(System.in);
        DatagramSocket socketUDP = new DatagramSocket();

        System.out.print("Nombre: ");
        String usuario = teclado.nextLine();
        mandarUDP("@hola#" + usuario, socketUDP);

        new Thread(() -> recibirUDP(socketUDP)).start();

        while (true) {
            String comando = teclado.nextLine();

            if (comando.startsWith("SUBIR")) {
                subirArchivo(comando.split(" ")[1]);
            } else if (comando.startsWith("BORRAR")) {
                borrarArchivo(comando.split(" ")[1]);
            } else {
                mandarUDP(comando, socketUDP);
            }

            if (comando.equalsIgnoreCase("SALIR")) {
                socketUDP.close();
                break;
            }
        }
    }

    private static void recibirUDP(DatagramSocket socketUDP) {
        try {
            byte[] buffer = new byte[1024];
            while (true) {
                DatagramPacket paquete = new DatagramPacket(buffer, buffer.length);
                socketUDP.receive(paquete);
                System.out.println(new String(paquete.getData(), 0, paquete.getLength()));
            }
        } catch (Exception e) {
            // Se ignoran errores al cerrar el socket
        }
    }

    private static void mandarUDP(String mensaje, DatagramSocket socketUDP) throws IOException {
        byte[] datos = mensaje.getBytes();
        DatagramPacket paquete = new DatagramPacket(datos, datos.length, InetAddress.getByName(SERVIDOR), PUERTO_UDP);
        socketUDP.send(paquete);
    }

    private static void subirArchivo(String rutaArchivo) throws IOException {

        File archivo = new File(rutaArchivo);
        if (!archivo.exists()) {
            System.out.println("No existe el fichero");
            return;
        }

        Socket socketTCP = new Socket(SERVIDOR, PUERTO_TCP);
        DataInputStream entrada = new DataInputStream(socketTCP.getInputStream());
        DataOutputStream salida = new DataOutputStream(socketTCP.getOutputStream());

        salida.writeUTF("SUBIR " + archivo.getName());
        entrada.readUTF();

        byte[] contenido = new FileInputStream(archivo).readAllBytes();
        salida.writeInt(contenido.length);
        salida.write(contenido);

        System.out.println(entrada.readUTF());
        socketTCP.close();
    }

    private static void borrarArchivo(String nombreArchivo) throws IOException {
        Socket socketTCP = new Socket(SERVIDOR, PUERTO_TCP);
        DataInputStream entrada = new DataInputStream(socketTCP.getInputStream());
        DataOutputStream salida = new DataOutputStream(socketTCP.getOutputStream());

        salida.writeUTF("BORRAR " + nombreArchivo);
        System.out.println(entrada.readUTF());
        socketTCP.close();
    }
}
