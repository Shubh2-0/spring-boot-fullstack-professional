package com.example.demo.site;

import com.example.demo.exception.ResourceNotFoundException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

@Service
public class SiteService {

    private final SiteRepository siteRepository;

    public SiteService(SiteRepository siteRepository) {
        this.siteRepository = siteRepository;
    }

    @Transactional
    public Site createSite(Site site) {
        site.setActive(true);
        return siteRepository.save(site);
    }

    public Site getSiteById(Long id) {
        return siteRepository.findById(id)
            .orElseThrow(() -> new ResourceNotFoundException("Site not found with id: " + id));
    }

    public List<Site> getAllSites() {
        return siteRepository.findAll();
    }
}
