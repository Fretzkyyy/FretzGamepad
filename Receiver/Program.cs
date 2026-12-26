using System;
using System.Diagnostics;
using System.Globalization;
using System.IO;
using System.Net;
using System.Net.Sockets;
using System.Text;
using System.Threading;
using System.Threading.Tasks;

using Nefarius.ViGEm.Client;
using Nefarius.ViGEm.Client.Targets;
using Nefarius.ViGEm.Client.Targets.Xbox360;

namespace FretzReceiver
{
    class Program
    {
        private const int Port = 5000;
        private static IXbox360Controller? controller;
        private static readonly object lockObj = new object();
        private static bool isConnectedSession = false;

        static async Task Main(string[] args)
        {
            Console.Title = "Fretz Gamepad - Windows Receiver (USB & Wi-Fi)";
            Console.ForegroundColor = ConsoleColor.Cyan;
            Console.WriteLine("==================================================");
            Console.WriteLine("        FRETZ GAMEPAD - WINDOWS RECEIVER          ");
            Console.WriteLine("==================================================");
            Console.ResetColor();

            try
            {
                var vigemClient = new ViGEmClient();
                controller = vigemClient.CreateXbox360Controller();
                controller.Connect();
                Console.WriteLine("[+] Virtual Xbox 360 Controller connected to Windows.");
            }
            catch (Exception ex)
            {
                Console.ForegroundColor = ConsoleColor.Red;
                Console.WriteLine($"[-] Failed to initialize ViGEm Bus: {ex.Message}");
                Console.ResetColor();
                return;
            }

            // Automatically locate adb.exe and run forward
            SetupAdbForward();

            // Start Wi-Fi TCP Listener
            TcpListener? wifiListener = null;
            try
            {
                wifiListener = new TcpListener(IPAddress.Any, Port);
                wifiListener.Start();
                Console.WriteLine($"[+] Wi-Fi Server listening on port {Port}...");
            }
            catch (Exception ex)
            {
                Console.WriteLine($"[!] Wi-Fi listener warning: {ex.Message}");
            }

            // Start background Wi-Fi client acceptance loop
            _ = Task.Run(async () =>
            {
                if (wifiListener == null) return;
                while (true)
                {
                    try
                    {
                        TcpClient client = await wifiListener.AcceptTcpClientAsync();
                        lock (lockObj)
                        {
                            if (isConnectedSession)
                            {
                                try { client.Close(); } catch { }
                                continue;
                            }
                            isConnectedSession = true;
                        }

                        _ = Task.Run(() => HandleClient(client, "Wi-Fi"));
                    }
                    catch { }
                }
            });

            Console.WriteLine("[+] Ready. Waiting for phone connection...\n");

            // Run USB ADB client connection loop in parallel
            while (true)
            {
                bool canConnect = false;
                lock (lockObj)
                {
                    canConnect = !isConnectedSession;
                }

                if (canConnect)
                {
                    try
                    {
                        TcpClient usbClient = new TcpClient();
                        var connectTask = usbClient.ConnectAsync("127.0.0.1", Port);
                        var delayTask = Task.Delay(2000);

                        if (await Task.WhenAny(connectTask, delayTask) == connectTask && usbClient.Connected)
                        {
                            lock (lockObj)
                            {
                                if (isConnectedSession)
                                {
                                    usbClient.Close();
                                    continue;
                                }
                                isConnectedSession = true;
                            }

                            await HandleClientAsync(usbClient, "USB ADB");
                        }
                    }
                    catch { }
                }

                await Task.Delay(1500);
            }
        }

        private static void SetupAdbForward()
        {
            try
            {
                string adbPath = "adb";
                string localAppData = Environment.GetFolderPath(Environment.SpecialFolder.LocalApplicationData);
                string sdkAdb = Path.Combine(localAppData, "Android", "Sdk", "platform-tools", "adb.exe");
                if (File.Exists(sdkAdb))
                {
                    adbPath = sdkAdb;
                }

                var psi = new ProcessStartInfo
                {
                    FileName = adbPath,
                    Arguments = "forward tcp:5000 tcp:5000",
                    RedirectStandardOutput = true,
                    RedirectStandardError = true,
                    UseShellExecute = false,
                    CreateNoWindow = true
                };
                using var p = Process.Start(psi);
                p?.WaitForExit(3000);
                Console.WriteLine($"[+] ADB forward active via: {adbPath}");
            }
            catch (Exception ex)
            {
                Console.WriteLine($"[!] ADB auto-forward note: {ex.Message}");
            }
        }

        private static async Task HandleClientAsync(TcpClient client, string mode)
        {
            try
            {
                using (client)
                using (NetworkStream stream = client.GetStream())
                {
                    if (mode == "Wi-Fi")
                    {
                        byte[] greetingBytes = Encoding.UTF8.GetBytes("FRETZ_READY\n");
                        await stream.WriteAsync(greetingBytes, 0, greetingBytes.Length);
                        await stream.FlushAsync();
                    }

                    Console.ForegroundColor = ConsoleColor.Green;
                    Console.WriteLine($"[+] Connected via {mode}! Streaming controller inputs...");
                    Console.ResetColor();

                    using (StreamReader reader = new StreamReader(stream, Encoding.UTF8))
                    {
                        string? line;
                        while ((line = await reader.ReadLineAsync()) != null)
                        {
                            ProcessInput(line.Trim());
                        }
                    }
                }
            }
            catch (Exception ex)
            {
                Console.WriteLine($"[!] Connection error ({mode}): {ex.Message}");
            }
            finally
            {
                ReleaseAll();
                lock (lockObj)
                {
                    isConnectedSession = false;
                }
                Console.ForegroundColor = ConsoleColor.Yellow;
                Console.WriteLine($"[-] Disconnected ({mode}). Waiting for reconnection...");
                Console.ResetColor();
            }
        }

        private static void HandleClient(TcpClient client, string mode)
        {
            HandleClientAsync(client, mode).GetAwaiter().GetResult();
        }

        private static void ProcessInput(string message)
        {
            if (controller == null || string.IsNullOrWhiteSpace(message)) return;
            if (message == "FRETZ_READY" || message == "FRETZ_ACK" || message == "FRETZ_HELLO" || message.StartsWith("RECEIVED:")) return;

            string[] parts = message.Split(':');

            if (parts.Length == 3 && parts[0] == "BUTTON")
            {
                bool pressed = parts[2] == "DOWN";

                switch (parts[1])
                {
                    case "A":
                        controller.SetButtonState(Xbox360Button.A, pressed);
                        break;
                    case "B":
                        controller.SetButtonState(Xbox360Button.B, pressed);
                        break;
                    case "X":
                        controller.SetButtonState(Xbox360Button.X, pressed);
                        break;
                    case "Y":
                        controller.SetButtonState(Xbox360Button.Y, pressed);
                        break;
                    case "LB":
                        controller.SetButtonState(Xbox360Button.LeftShoulder, pressed);
                        break;
                    case "RB":
                        controller.SetButtonState(Xbox360Button.RightShoulder, pressed);
                        break;
                    case "L3":
                        controller.SetButtonState(Xbox360Button.LeftThumb, pressed);
                        break;
                    case "R3":
                        controller.SetButtonState(Xbox360Button.RightThumb, pressed);
                        break;
                    case "LT":
                        controller.SetSliderValue(Xbox360Slider.LeftTrigger, (byte)(pressed ? 255 : 0));
                        break;
                    case "RT":
                        controller.SetSliderValue(Xbox360Slider.RightTrigger, (byte)(pressed ? 255 : 0));
                        break;
                    case "SELECT":
                    case "VIEW":
                        controller.SetButtonState(Xbox360Button.Back, pressed);
                        break;
                    case "START":
                    case "MENU":
                        controller.SetButtonState(Xbox360Button.Start, pressed);
                        break;
                    case "HOME":
                        controller.SetButtonState(Xbox360Button.Guide, pressed);
                        break;
                }

                Console.WriteLine($"Input: {message}");
            }
            else if (parts.Length == 3 && parts[0] == "DPAD")
            {
                bool pressed = parts[2] == "DOWN";

                switch (parts[1])
                {
                    case "UP":
                        controller.SetButtonState(Xbox360Button.Up, pressed);
                        break;
                    case "DOWN":
                        controller.SetButtonState(Xbox360Button.Down, pressed);
                        break;
                    case "LEFT":
                        controller.SetButtonState(Xbox360Button.Left, pressed);
                        break;
                    case "RIGHT":
                        controller.SetButtonState(Xbox360Button.Right, pressed);
                        break;
                }

                Console.WriteLine($"Input: {message}");
            }
            else if (parts.Length == 6 && parts[0] == "JOYSTICK" && parts[2] == "X" && parts[4] == "Y")
            {
                if (float.TryParse(parts[3], NumberStyles.Float, CultureInfo.InvariantCulture, out float x) &&
                    float.TryParse(parts[5], NumberStyles.Float, CultureInfo.InvariantCulture, out float y))
                {
                    short axisX = ToAxis(x);
                    short axisY = ToAxis(-y);

                    if (parts[1] == "LEFT")
                    {
                        controller.SetAxisValue(Xbox360Axis.LeftThumbX, axisX);
                        controller.SetAxisValue(Xbox360Axis.LeftThumbY, axisY);
                    }
                    else if (parts[1] == "RIGHT")
                    {
                        controller.SetAxisValue(Xbox360Axis.RightThumbX, axisX);
                        controller.SetAxisValue(Xbox360Axis.RightThumbY, axisY);
                    }
                }

                Console.WriteLine($"Input: {message}");
            }
        }

        private static short ToAxis(float value)
        {
            value = Math.Clamp(value, -1f, 1f);
            return (short)Math.Round(value * 32767f);
        }

        private static void ReleaseAll()
        {
            if (controller == null) return;
            try
            {
                controller.SetButtonState(Xbox360Button.A, false);
                controller.SetButtonState(Xbox360Button.B, false);
                controller.SetButtonState(Xbox360Button.X, false);
                controller.SetButtonState(Xbox360Button.Y, false);

                controller.SetButtonState(Xbox360Button.LeftShoulder, false);
                controller.SetButtonState(Xbox360Button.RightShoulder, false);

                controller.SetButtonState(Xbox360Button.LeftThumb, false);
                controller.SetButtonState(Xbox360Button.RightThumb, false);

                controller.SetButtonState(Xbox360Button.Up, false);
                controller.SetButtonState(Xbox360Button.Down, false);
                controller.SetButtonState(Xbox360Button.Left, false);
                controller.SetButtonState(Xbox360Button.Right, false);

                controller.SetButtonState(Xbox360Button.Start, false);
                controller.SetButtonState(Xbox360Button.Back, false);
                controller.SetButtonState(Xbox360Button.Guide, false);

                controller.SetSliderValue(Xbox360Slider.LeftTrigger, 0);
                controller.SetSliderValue(Xbox360Slider.RightTrigger, 0);

                controller.SetAxisValue(Xbox360Axis.LeftThumbX, 0);
                controller.SetAxisValue(Xbox360Axis.LeftThumbY, 0);
                controller.SetAxisValue(Xbox360Axis.RightThumbX, 0);
                controller.SetAxisValue(Xbox360Axis.RightThumbY, 0);
            }
            catch { }
        }
    }
}
