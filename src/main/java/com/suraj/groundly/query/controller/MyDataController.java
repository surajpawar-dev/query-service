package com.suraj.groundly.query.controller;

import com.suraj.groundly.query.account.MyDataDeletion;
import com.suraj.groundly.query.account.MyDataExport;
import com.suraj.groundly.query.account.MyDataService;
import com.suraj.groundly.query.common.ApiPaths;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;
import reactor.core.publisher.Mono;

/** The signed-in person's own chats and answers: download them, or delete all of them. */
@RestController
public class MyDataController {

    private final MyDataService myData;

    public MyDataController(MyDataService myData) {
        this.myData = myData;
    }

    @GetMapping(ApiPaths.MY_DATA)
    public Mono<ResponseEntity<MyDataExport>> export() {
        return myData.export()
                .map(body -> ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(body));
    }

    @DeleteMapping(ApiPaths.MY_DATA)
    public Mono<MyDataDeletion> delete() {
        return myData.delete();
    }
}
