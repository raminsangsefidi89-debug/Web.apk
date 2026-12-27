using System.Diagnostics;
using System.Text;

namespace ADBClipboardSync.Services;

public sealed class ProcessResult
{
    public bool Started { get; init; }
    public bool TimedOut { get; init; }
    public int ExitCode { get; init; } = 1;
    public string Output { get; init; } = string.Empty;
    public string Error { get; init; } = string.Empty;
    public bool Succeeded => Started && !TimedOut && ExitCode == 0;
}

public static class ProcessRunner
{
    public static async Task<ProcessResult> RunAsync(
        string fileName,
        IReadOnlyList<string> arguments,
        int timeoutMs)
    {
        var startInfo = new ProcessStartInfo
        {
            FileName = fileName,
            UseShellExecute = false,
            RedirectStandardInput = true,
            RedirectStandardOutput = true,
            RedirectStandardError = true,
            CreateNoWindow = true,
            StandardOutputEncoding = Encoding.UTF8,
            StandardErrorEncoding = Encoding.UTF8,
        };
        foreach (var argument in arguments) startInfo.ArgumentList.Add(argument);

        using var process = new Process { StartInfo = startInfo };
        try
        {
            if (!process.Start()) return new ProcessResult { Error = $"Could not start {fileName}." };
            process.StandardInput.Close();
        }
        catch (Exception ex)
        {
            return new ProcessResult { Error = $"Could not start {fileName}: {ex.Message}" };
        }

        using var timeout = new CancellationTokenSource(timeoutMs);
        var stdout = process.StandardOutput.ReadToEndAsync();
        var stderr = process.StandardError.ReadToEndAsync();
        try
        {
            await process.WaitForExitAsync(timeout.Token).ConfigureAwait(false);
            await Task.WhenAll(stdout, stderr).ConfigureAwait(false);
            return new ProcessResult
            {
                Started = true,
                ExitCode = process.ExitCode,
                Output = stdout.Result,
                Error = stderr.Result,
            };
        }
        catch (OperationCanceledException)
        {
            try { if (!process.HasExited) process.Kill(entireProcessTree: true); } catch { }
            try { await process.WaitForExitAsync().ConfigureAwait(false); } catch { }
            try { await Task.WhenAll(stdout, stderr).ConfigureAwait(false); } catch { }
            return new ProcessResult
            {
                Started = true,
                TimedOut = true,
                ExitCode = 1,
                Output = stdout.IsCompletedSuccessfully ? stdout.Result : string.Empty,
                Error = stderr.IsCompletedSuccessfully ? stderr.Result : "The ADB process timed out.",
            };
        }
        catch (Exception ex)
        {
            try { if (!process.HasExited) process.Kill(entireProcessTree: true); } catch { }
            return new ProcessResult
            {
                Started = true,
                Output = stdout.IsCompletedSuccessfully ? stdout.Result : string.Empty,
                Error = $"Could not wait for {fileName}: {ex.Message}",
            };
        }
    }
}
