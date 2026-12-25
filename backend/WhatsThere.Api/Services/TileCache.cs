namespace WhatsThere.Api.Services;

public static class TileCache
{
    // Over maxBytes: deletes the least recently written tiles until 90 % of it remain.
    public static void Trim(DirectoryInfo root, long maxBytes)
    {
        if (!root.Exists) return;
        var files = root.EnumerateFiles("*.png", SearchOption.AllDirectories).OrderBy(f => f.LastWriteTimeUtc).ToList();
        var total = files.Sum(f => f.Length);
        if (total <= maxBytes) return;
        foreach (var file in files.TakeWhile(_ => total > maxBytes * 9 / 10))
        {
            total -= file.Length;
            file.Delete();
        }
    }
}
