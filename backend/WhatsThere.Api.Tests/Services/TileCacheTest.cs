using WhatsThere.Api.Services;

namespace WhatsThere.Api.Tests.Services;

public class TileCacheTest
{
    [Fact]
    public void OverTheLimitTheOldestTilesGoUntil90PercentRemain()
    {
        var root = Directory.CreateTempSubdirectory("tiles-");
        try
        {
            for (var i = 0; i < 10; i++)
            {
                var file = Path.Combine(root.FullName, "15", $"{i}.png");
                Directory.CreateDirectory(Path.GetDirectoryName(file)!);
                File.WriteAllBytes(file, new byte[100]);
                File.SetLastWriteTimeUtc(file, DateTime.UtcNow.AddMinutes(i)); // 0 is the oldest
            }

            TileCache.Trim(root, maxBytes: 950); // 1000 bytes: over the limit, down to at most 855

            var left = root.EnumerateFiles("*.png", SearchOption.AllDirectories).Select(f => f.Name).Order().ToList();
            Assert.Equal(8, left.Count);
            Assert.DoesNotContain("0.png", left);
            Assert.DoesNotContain("1.png", left);

            TileCache.Trim(root, maxBytes: 950); // under the limit now: nothing more goes
            Assert.Equal(8, root.EnumerateFiles("*.png", SearchOption.AllDirectories).Count());
        }
        finally
        {
            root.Delete(recursive: true);
        }
    }
}
