using System.Runtime.InteropServices;
using System.Windows;
using System.Windows.Interop;
using System.Windows.Media;
using System.Windows.Media.Imaging;
using ADBClipboardSync.Models;

namespace ADBClipboardSync.Services;

public static class ImageCodec
{
    public static BitmapSource Decode(byte[] bytes, ImageEncoding encoding)
    {
        if (bytes.Length == 0) throw new InvalidDataException("The clipboard image is empty.");
        if (encoding == ImageEncoding.Dib) return DibToBitmapSource(bytes);
        using var stream = new MemoryStream(bytes, writable: false);
        var image = new BitmapImage();
        image.BeginInit();
        image.CacheOption = BitmapCacheOption.OnLoad;
        image.StreamSource = stream;
        image.EndInit();
        image.Freeze();
        return image;
    }

    public static byte[] EncodePng(BitmapSource source)
    {
        var encoder = new PngBitmapEncoder();
        encoder.Frames.Add(BitmapFrame.Create(source));
        using var stream = new MemoryStream();
        encoder.Save(stream);
        return stream.ToArray();
    }

    public static byte[] BitmapSourceToDib(BitmapSource source)
    {
        var converted = new FormatConvertedBitmap(source, PixelFormats.Bgr32, null, 0);
        converted.Freeze();
        var width = converted.PixelWidth;
        var height = converted.PixelHeight;
        if (width <= 0 || height <= 0 || (long)width * height * 4 > ClipboardClip.MaximumPayloadBytes)
            throw new InvalidDataException("The clipboard image dimensions are not supported.");
        var stride = width * 4;
        var pixels = new byte[stride * height];
        converted.CopyPixels(pixels, stride, 0);
        // CF_DIB uses bottom-up rows by convention.
        for (var row = 0; row < height / 2; row++)
        {
            var top = row * stride;
            var bottom = (height - row - 1) * stride;
            for (var column = 0; column < stride; column++)
            {
                var temporary = pixels[top + column];
                pixels[top + column] = pixels[bottom + column];
                pixels[bottom + column] = temporary;
            }
        }
        var dib = new byte[40 + pixels.Length];
        WriteInt(dib, 0, 40);
        WriteInt(dib, 4, width);
        WriteInt(dib, 8, height);
        WriteShort(dib, 12, 1);
        WriteShort(dib, 14, 32);
        WriteInt(dib, 16, 0);
        WriteInt(dib, 20, pixels.Length);
        Buffer.BlockCopy(pixels, 0, dib, 40, pixels.Length);
        return dib;
    }

    private static void WriteInt(byte[] buffer, int offset, int value) => Buffer.BlockCopy(BitConverter.GetBytes(value), 0, buffer, offset, 4);
    private static void WriteShort(byte[] buffer, int offset, short value) => Buffer.BlockCopy(BitConverter.GetBytes(value), 0, buffer, offset, 2);

    private static BitmapSource DibToBitmapSource(byte[] dib)
    {
        if (dib.Length < 40) throw new InvalidDataException("The DIB header is truncated.");
        var headerSize = ReadInt(dib, 0);
        var width = ReadInt(dib, 4);
        var rawHeight = ReadInt(dib, 8);
        var planes = ReadShort(dib, 12);
        var bitCount = ReadShort(dib, 14);
        var compression = ReadInt(dib, 16);
        if (headerSize < 40 || width <= 0 || rawHeight == 0 || rawHeight == int.MinValue || planes != 1)
            throw new InvalidDataException("The DIB header is invalid.");
        var height = Math.Abs(rawHeight);
        if (width > 16384 || height > 16384 || bitCount is not (1 or 4 or 8 or 16 or 24 or 32))
            throw new InvalidDataException("The DIB dimensions or format are not supported.");
        if (compression is not (0 or 3)) throw new InvalidDataException("The DIB compression is not supported.");
        long offset = headerSize;
        if (compression == 3 && headerSize == 40) offset += 12;
        if (bitCount <= 8)
        {
            var colors = ReadInt(dib, 32);
            if (colors == 0) colors = 1 << bitCount;
            offset += (long)colors * 4;
        }
        var rowStride = ((long)width * bitCount + 31) / 32 * 4;
        if (offset >= dib.Length || rowStride <= 0 || rowStride * height > dib.Length - offset)
            throw new InvalidDataException("The DIB pixel data is truncated.");
        var pixelCount = checked((int)(rowStride * height));
        var pixels = new byte[pixelCount];
        Buffer.BlockCopy(dib, (int)offset, pixels, 0, pixels.Length);
        var info = dib.Take((int)offset).ToArray();
        var screen = GetDC(IntPtr.Zero);
        if (screen == IntPtr.Zero) throw new InvalidOperationException("Could not acquire a Windows graphics context.");
        var memory = CreateCompatibleDC(screen);
        var bitmap = CreateCompatibleBitmap(screen, width, height);
        try
        {
            if (memory == IntPtr.Zero || bitmap == IntPtr.Zero) throw new InvalidOperationException("Could not create a Windows bitmap.");
            var infoHandle = GCHandle.Alloc(info, GCHandleType.Pinned);
            var pixelHandle = GCHandle.Alloc(pixels, GCHandleType.Pinned);
            try
            {
                var copied = SetDIBits(memory, bitmap, 0, (uint)height, pixelHandle.AddrOfPinnedObject(), infoHandle.AddrOfPinnedObject(), 0);
                if (copied == 0) throw new InvalidDataException("Windows could not decode the DIB image.");
            }
            finally
            {
                if (infoHandle.IsAllocated) infoHandle.Free();
                if (pixelHandle.IsAllocated) pixelHandle.Free();
            }
            var source = Imaging.CreateBitmapSourceFromHBitmap(bitmap, IntPtr.Zero, Int32Rect.Empty, BitmapSizeOptions.FromEmptyOptions());
            source.Freeze();
            return source;
        }
        finally
        {
            if (bitmap != IntPtr.Zero) DeleteObject(bitmap);
            if (memory != IntPtr.Zero) DeleteDC(memory);
            ReleaseDC(IntPtr.Zero, screen);
        }
    }

    private static int ReadInt(byte[] data, int offset) => BitConverter.ToInt32(data, offset);
    private static short ReadShort(byte[] data, int offset) => BitConverter.ToInt16(data, offset);

    [DllImport("user32.dll")] private static extern IntPtr GetDC(IntPtr hWnd);
    [DllImport("user32.dll")] private static extern int ReleaseDC(IntPtr hWnd, IntPtr hDC);
    [DllImport("gdi32.dll")] private static extern IntPtr CreateCompatibleDC(IntPtr hdc);
    [DllImport("gdi32.dll")] private static extern bool DeleteDC(IntPtr hdc);
    [DllImport("gdi32.dll")] private static extern IntPtr CreateCompatibleBitmap(IntPtr hdc, int width, int height);
    [DllImport("gdi32.dll")] private static extern bool DeleteObject(IntPtr ho);
    [DllImport("gdi32.dll")] private static extern int SetDIBits(IntPtr hdc, IntPtr hbmp, uint start, uint lines, IntPtr bits, IntPtr bitsInfo, uint usage);
}
